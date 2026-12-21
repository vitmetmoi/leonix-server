package com.example.myapp.features.auth;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CustomUserDetailsServiceTest {

    @Test
    void normalizesStoredRoleWithRolePrefixWithoutDuplicatingAuthorityPrefix() {
        UserRepository repository = mock(UserRepository.class);
        User user = User.builder()
                .email("admin@example.com")
                .password("hash")
                .fullName("Admin")
                .role("ROLE_ADMIN")
                .status("ACTIVE")
                .build();
        when(repository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));

        var details = new CustomUserDetailsService(repository).loadUserByUsername(user.getEmail());

        assertTrue(details.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority())));
    }
}
