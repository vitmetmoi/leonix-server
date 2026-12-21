package com.example.myapp.features.auth;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserLlmConfigCryptoTest {

    @Test
    void preservesValidHexSalt() {
        String salt = "0123456789abcdef0123456789abcdef";

        assertEquals(salt, UserLlmConfigCrypto.normalizeSalt(salt));
    }

    @Test
    void convertsTextSaltToStableHexSalt() {
        String normalized = UserLlmConfigCrypto.normalizeSalt("my-local-dev-salt");

        assertTrue(normalized.matches("[0-9a-f]{64}"));
        assertEquals(normalized, UserLlmConfigCrypto.normalizeSalt("my-local-dev-salt"));
    }
}
