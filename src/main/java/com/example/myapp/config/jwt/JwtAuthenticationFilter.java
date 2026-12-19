package com.example.myapp.config.jwt;

import com.example.myapp.features.auth.AuthServiceImpl;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.auth.UserApiKey;
import com.example.myapp.features.auth.UserRepository;
import com.example.myapp.features.auth.UserApiKeyRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
@Slf4j
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String API_KEY_PREFIX = "leonix_sk_";

    private final JwtUtils jwtUtils;
    private final UserDetailsService userDetailsService;
    private final UserApiKeyRepository userApiKeyRepository;
    private final UserRepository userRepository;

    private User loadUser(String email) {
        return userRepository.findByEmail(email).orElseThrow(() -> new IllegalArgumentException("User not found"));
    }

    private boolean tokenVersionMatches(String token, User user) {
        Integer version = jwtUtils.extractClaim(token, claims -> claims.get("tokenVersion", Integer.class));
        return version == null ? user.getTokenVersion() == 0 : version.equals(user.getTokenVersion());
    }

    private void setAuthentication(HttpServletRequest request, UserDetails userDetails) {
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private void touchLastUsed(UserApiKey apiKey) {
        try {
            apiKey.setLastUsedAt(LocalDateTime.now());
            userApiKeyRepository.save(apiKey);
        } catch (Exception ex) {
            log.debug("Could not update API key lastUsedAt: {}", ex.getMessage());
        }
    }

    private String parseBearer(HttpServletRequest request) {
        String headerAuth = request.getHeader("Authorization");
        if (StringUtils.hasText(headerAuth) && headerAuth.startsWith("Bearer ")) return headerAuth.substring(7).trim();
        String xApiKey = request.getHeader("X-API-Key");
        return StringUtils.hasText(xApiKey) ? xApiKey.trim() : null;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        try {
            String token = parseBearer(request);
            if (token != null) {
                if (token.startsWith(API_KEY_PREFIX)) {
                    String hashed = AuthServiceImpl.sha256Hex(token);
                    userApiKeyRepository.findActiveWithUserByHashedKey(hashed).ifPresent(apiKey -> {
                        if (apiKey.getUser() != null && "ACTIVE".equalsIgnoreCase(apiKey.getUser().getStatus())) {
                            UserDetails userDetails = userDetailsService.loadUserByUsername(apiKey.getUser().getEmail());
                            setAuthentication(request, userDetails);
                            touchLastUsed(apiKey);
                            log.debug("Authenticated user '{}' via Developer API Key ({})",
                                    apiKey.getUser().getEmail(), apiKey.getKeyPrefix());
                        }
                    });
                } else if (jwtUtils.validateToken(token)) {
                    String username = jwtUtils.extractUsername(token);
                    User user = loadUser(username);
                    UserDetails userDetails = userDetailsService.loadUserByUsername(username);
                    if (userDetails.isEnabled() && tokenVersionMatches(token, user)) {
                        setAuthentication(request, userDetails);
                        log.debug("Authenticated user '{}' with JWT token", username);
                    }
                }
            }
        } catch (Exception e) {
            SecurityContextHolder.clearContext();
            log.error("Cannot set user authentication in security context: {}", e.getMessage());
        }

        filterChain.doFilter(request, response);
    }

}
