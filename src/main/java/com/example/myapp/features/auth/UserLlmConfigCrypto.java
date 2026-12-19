package com.example.myapp.features.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.encrypt.Encryptors;
import org.springframework.security.crypto.encrypt.TextEncryptor;
import org.springframework.stereotype.Component;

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
        this.encryptor = Encryptors.text(password, salt);
    }

    public String encrypt(String value) {
        return value == null || value.isBlank() ? value : encryptor.encrypt(value);
    }

    public String decrypt(String value) {
        return value == null || value.isBlank() ? value : encryptor.decrypt(value);
    }
}
