package com.example.myapp.features.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.encrypt.Encryptors;
import org.springframework.security.crypto.encrypt.TextEncryptor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

@Component
public class UserLlmConfigCrypto {
    private final TextEncryptor encryptor;

    public UserLlmConfigCrypto(
            @Value("${app.llm-config.encryption-password:}") String password,
            @Value("${app.llm-config.encryption-salt:}") String salt
    ) {
        if (password == null || password.isBlank() || salt == null || salt.isBlank()) {
            throw new IllegalStateException("app.llm-config.encryption-password and encryption-salt are required");
        }
        this.encryptor = Encryptors.text(password, normalizeSalt(salt));
    }

    static String normalizeSalt(String salt) {
        String trimmed = salt.trim();
        if (trimmed.matches("[0-9a-fA-F]{32,}")) {
            return trimmed;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(trimmed.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                hex.append(String.format("%02x", value));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable for encryption salt normalization", ex);
        }
    }

    public String encrypt(String value) {
        return value == null || value.isBlank() ? value : encryptor.encrypt(value);
    }

    public String decrypt(String value) {
        return value == null || value.isBlank() ? value : encryptor.decrypt(value);
    }
}
