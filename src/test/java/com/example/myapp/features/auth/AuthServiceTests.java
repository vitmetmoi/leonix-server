package com.example.myapp.features.auth;

import com.example.myapp.config.jwt.JwtUtils;
import com.example.myapp.exception.GlobalExceptionHandler;
import com.example.myapp.features.auth.dto.ForgotPasswordRequest;
import com.example.myapp.features.auth.dto.LoginRequest;
import com.example.myapp.features.auth.dto.ResetPasswordRequest;
import com.example.myapp.features.mail.EmailService;
import com.example.myapp.features.wallet.WalletService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTests {

    @Mock
    private UserRepository userRepository;

    @Mock
    private ForgotPasswordHistoryRepository forgotPasswordHistoryRepository;

    @Mock
    private EmailService emailService;

    @Mock
    private TurnstileService turnstileService;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtUtils jwtUtils;

    @Mock
    private UserLlmConfigCrypto userLlmConfigCrypto;

    @Mock
    private GoogleTokenVerifier googleTokenVerifier;

    @Mock
    private WalletService walletService;

    @InjectMocks
    private AuthServiceImpl authService;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void shouldLoginSuccessfullyWhenCredentialsAreValid() {
        User user = User.builder()
                .id(1L)
                .email("test@example.com")
                .password("encoded_pass")
                .fullName("Test User")
                .role("USER")
                .build();

        when(turnstileService.verify(any(), isNull())).thenReturn(true);
        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password123", "encoded_pass")).thenReturn(true);
        when(jwtUtils.generateToken(eq("test@example.com"), any())).thenReturn("mocked.jwt.token");

        var response = authService.login(new LoginRequest("test@example.com", "password123"));

        assertNotNull(response);
        assertEquals("mocked.jwt.token", response.getToken());
        assertEquals("test@example.com", response.getEmail());
    }

    @Test
    void forgotPasswordSavesHistoryAndSendsEmailForActiveUser() {
        when(turnstileService.verify(any(), isNull())).thenReturn(true);
        User user = User.builder()
                .id(10L)
                .email("alice@example.com")
                .password("hash")
                .fullName("Alice")
                .role("USER")
                .status("ACTIVE")
                .build();

        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(forgotPasswordHistoryRepository.findByEmailOrderByCreatedAtDesc("alice@example.com"))
                .thenReturn(Collections.emptyList());

        authService.forgotPassword(ForgotPasswordRequest.builder().email("  alice@example.com ").build());

        ArgumentCaptor<ForgotPasswordHistory> historyCaptor = ArgumentCaptor.forClass(ForgotPasswordHistory.class);
        verify(forgotPasswordHistoryRepository).save(historyCaptor.capture());
        ForgotPasswordHistory saved = historyCaptor.getValue();
        assertEquals("alice@example.com", saved.getEmail());
        assertFalse(Boolean.TRUE.equals(saved.getUsed()));
        assertTrue(saved.getExpiresAt().isAfter(LocalDateTime.now().plusMinutes(20)));

        ArgumentCaptor<String> linkCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendForgotPasswordEmail(eq("alice@example.com"), linkCaptor.capture());
        assertTrue(linkCaptor.getValue().startsWith("http://localhost:3000/reset-password?token="));
        assertEquals(64, saved.getToken().length());
        assertTrue(!linkCaptor.getValue().endsWith(saved.getToken()));
    }

    @Test
    void forgotPasswordIgnoresMissingOrSuspendedUserWithoutSendingEmail() {
        when(turnstileService.verify(any(), isNull())).thenReturn(true);
        when(userRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());
        assertDoesNotThrow(() -> authService.forgotPassword(new ForgotPasswordRequest("missing@example.com", null)));
        verify(emailService, never()).sendForgotPasswordEmail(anyString(), anyString());

        User disabled = User.builder()
                .id(2L)
                .email("locked@example.com")
                .password("hash")
                .fullName("Locked")
                .role("USER")
                .status("SUSPENDED")
                .build();
        when(userRepository.findByEmail("locked@example.com")).thenReturn(Optional.of(disabled));
        assertDoesNotThrow(() -> authService.forgotPassword(new ForgotPasswordRequest("locked@example.com", null)));
        verify(emailService, never()).sendForgotPasswordEmail(anyString(), anyString());
    }

    @Test
    void forgotPasswordEnforcesFiveMinuteCooldown() {
        when(turnstileService.verify(any(), isNull())).thenReturn(true);
        User user = User.builder()
                .id(11L)
                .email("cooldown@example.com")
                .password("hash")
                .fullName("Cooldown User")
                .role("USER")
                .status("ACTIVE")
                .build();
        ForgotPasswordHistory recent = ForgotPasswordHistory.builder()
                .email("cooldown@example.com")
                .token("tok-1")
                .createdAt(LocalDateTime.now().minusMinutes(2))
                .expiresAt(LocalDateTime.now().plusMinutes(28))
                .build();

        when(userRepository.findByEmail("cooldown@example.com")).thenReturn(Optional.of(user));
        when(forgotPasswordHistoryRepository.findByEmailOrderByCreatedAtDesc("cooldown@example.com"))
                .thenReturn(List.of(recent));

        assertThrows(IllegalArgumentException.class,
                () -> authService.forgotPassword(new ForgotPasswordRequest("cooldown@example.com", null)));
        verify(emailService, never()).sendForgotPasswordEmail(anyString(), anyString());
    }

    @Test
    void resetPasswordUpdatesUserPasswordAndMarksTokenUsed() {
        User user = User.builder()
                .id(12L)
                .email("reset@example.com")
                .password("old_hash")
                .fullName("Reset User")
                .role("USER")
                .status("ACTIVE")
                .build();
        ForgotPasswordHistory history = ForgotPasswordHistory.builder()
                .id(5L)
                .email("reset@example.com")
                .token("valid-reset-token")
                .used(false)
                .expiresAt(LocalDateTime.now().plusMinutes(15))
                .build();

        when(forgotPasswordHistoryRepository.findByToken(ResetTokenHasher.hash("valid-reset-token"))).thenReturn(Optional.of(history));
        when(userRepository.findByEmail("reset@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.encode("newPass123")).thenReturn("encoded_new_pass");

        authService.resetPassword(new ResetPasswordRequest("valid-reset-token", "newPass123"));

        assertEquals("encoded_new_pass", user.getPassword());
        assertTrue(Boolean.TRUE.equals(history.getUsed()));
        verify(userRepository).save(user);
        verify(forgotPasswordHistoryRepository).save(history);
    }

    @Test
    void resetPasswordRejectsUsedOrExpiredToken() {
        ForgotPasswordHistory usedToken = ForgotPasswordHistory.builder()
                .email("u@example.com")
                .token("used-tok")
                .used(true)
                .expiresAt(LocalDateTime.now().plusMinutes(10))
                .build();
        when(forgotPasswordHistoryRepository.findByToken(ResetTokenHasher.hash("used-tok"))).thenReturn(Optional.of(usedToken));
        assertThrows(IllegalArgumentException.class,
                () -> authService.resetPassword(new ResetPasswordRequest("used-tok", "newPass123")));

        ForgotPasswordHistory expiredToken = ForgotPasswordHistory.builder()
                .email("u@example.com")
                .token("expired-tok")
                .used(false)
                .expiresAt(LocalDateTime.now().minusMinutes(1))
                .build();
        when(forgotPasswordHistoryRepository.findByToken(ResetTokenHasher.hash("expired-tok"))).thenReturn(Optional.of(expiredToken));
        assertThrows(IllegalArgumentException.class,
                () -> authService.resetPassword(new ResetPasswordRequest("expired-tok", "newPass123")));
    }

    @Test
    void googleLoginUsesVerifiedClaimsOnly() {
        when(turnstileService.verify(any(), isNull())).thenReturn(true);
        when(googleTokenVerifier.verify("google-token"))
                .thenReturn(new GoogleTokenVerifier.VerifiedGoogleUser("google@example.com", "Google User", "https://example.com/avatar.png"));
        when(userRepository.findByEmail("google@example.com")).thenReturn(Optional.of(User.builder()
                .id(22L).email("google@example.com").fullName("Old Name").role("USER").status("ACTIVE").tokenVersion(0).build()));
        when(jwtUtils.generateToken(eq("google@example.com"), any())).thenReturn("jwt");

        var response = authService.googleLogin(new com.example.myapp.features.auth.dto.GoogleAuthRequest(
                "google-token", "attacker@example.com", "Attacker", "https://attacker.example/avatar.png", "turnstile"));

        assertEquals("google@example.com", response.getEmail());
        assertEquals("jwt", response.getToken());
        verify(userRepository).findByEmail("google@example.com");
        verify(userRepository, never()).findByEmail("attacker@example.com");
    }

    @Test
    void googleLoginRejectsInvalidTurnstile() {
        when(turnstileService.verify(any(), isNull())).thenReturn(false);
        assertThrows(BadCredentialsException.class, () -> authService.googleLogin(new com.example.myapp.features.auth.dto.GoogleAuthRequest()));
        verifyNoInteractions(googleTokenVerifier);
    }

    @Test
    void getCurrentUserValidatesAuthenticatedActiveUser() {
        assertThrows(BadCredentialsException.class, () -> authService.getCurrentUser());

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("active@example.com", null, Collections.emptyList())
        );
        User activeUser = User.builder()
                .id(77L)
                .email("active@example.com")
                .password("hash")
                .fullName("Active User")
                .role("USER")
                .status("ACTIVE")
                .build();
        when(userRepository.findByEmail("active@example.com")).thenReturn(Optional.of(activeUser));
        assertEquals(77L, authService.getCurrentUser().getId());

        User disabledUser = User.builder()
                .id(78L)
                .email("active@example.com")
                .password("hash")
                .fullName("Disabled User")
                .role("USER")
                .status("SUSPENDED")
                .build();
        when(userRepository.findByEmail("active@example.com")).thenReturn(Optional.of(disabledUser));
        assertThrows(BadCredentialsException.class, () -> authService.getCurrentUser());
    }

    @Test
    void globalExceptionHandlerMaps401And403Cleanly() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        var res401 = handler.handleBadCredentials(new BadCredentialsException("bad"));
        var res403 = handler.handleAccessDenied(new AccessDeniedException("forbidden"));

        assertEquals(HttpStatus.UNAUTHORIZED, res401.getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, res403.getStatusCode());
    }
}

