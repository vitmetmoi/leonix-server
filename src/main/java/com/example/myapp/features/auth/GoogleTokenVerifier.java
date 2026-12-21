package com.example.myapp.features.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Instant;

@Component
@RequiredArgsConstructor
public class GoogleTokenVerifier {
    private static final String TOKENINFO_URL = "https://oauth2.googleapis.com/tokeninfo";

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    @Value("${google.client-id:}")
    private String clientId;

    public VerifiedGoogleUser verify(String idToken) {
        if (idToken == null || idToken.isBlank() || clientId == null || clientId.isBlank()) {
            throw new IllegalArgumentException("Google authentication is not configured");
        }
        try {
            String url = UriComponentsBuilder.fromUriString(TOKENINFO_URL)
                    .queryParam("id_token", idToken.trim())
                    .toUriString();
            ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
            JsonNode claims = objectMapper.readTree(response.getBody());
            String issuer = claims.path("iss").asText();
            String audience = claims.path("aud").asText();
            String email = claims.path("email").asText();
            boolean verified = claims.path("email_verified").asBoolean(false);
            long expiry = claims.path("exp").asLong(0);
            if (!("accounts.google.com".equals(issuer) || "https://accounts.google.com".equals(issuer))
                    || !clientId.equals(audience) || !verified || email.isBlank()
                    || expiry <= Instant.now().getEpochSecond()) {
                throw new IllegalArgumentException("Google ID token claims are invalid");
            }
            return new VerifiedGoogleUser(email, claims.path("name").asText(""), claims.path("picture").asText(""));
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Google ID token verification failed", ex);
        }
    }

    public record VerifiedGoogleUser(String email, String name, String avatarUrl) {}
}
