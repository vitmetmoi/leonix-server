package com.example.myapp;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class PasswordHashTest {
    @Test
    void generateHash() {
        System.out.println(new BCryptPasswordEncoder().encode("REPLACE_WITH_NEW_PASSWORD"));
    }
}
