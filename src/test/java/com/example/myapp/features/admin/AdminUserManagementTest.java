package com.example.myapp.features.admin;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.auth.UserRepository;
import com.example.myapp.features.admin.dto.AdminUpdateUserRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class AdminUserManagementTest {

    @Autowired
    private AdminService adminService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void updateUser_updatesProfileAndOnlyReplacesPasswordWhenProvided() {
        User user = userRepository.save(User.builder()
                .email("user-" + UUID.randomUUID() + "@example.com")
                .password(passwordEncoder.encode("old-password"))
                .fullName("Old Name")
                .role("USER")
                .status("ACTIVE")
                .build());

        AdminUpdateUserRequest request = new AdminUpdateUserRequest(
                "updated@example.com", "Updated Name", "ADMIN", "DISABLED", "new-password");

        var response = adminService.updateUser(user.getId(), request);
        User saved = userRepository.findById(user.getId()).orElseThrow();

        assertEquals("updated@example.com", response.getEmail());
        assertEquals("Updated Name", saved.getFullName());
        assertEquals("ADMIN", saved.getRole());
        assertEquals("DISABLED", saved.getStatus());
        assertTrue(passwordEncoder.matches("new-password", saved.getPassword()));
        assertFalse(passwordEncoder.matches("old-password", saved.getPassword()));
    }

    @Test
    void updateUser_rejectsUnsupportedRole() {
        User user = userRepository.save(User.builder()
                .email("user-" + UUID.randomUUID() + "@example.com")
                .password(passwordEncoder.encode("old-password"))
                .fullName("Old Name")
                .role("USER")
                .status("ACTIVE")
                .build());

        AdminUpdateUserRequest request = new AdminUpdateUserRequest(
                user.getEmail(), "Updated Name", "OWNER", "ACTIVE", null);

        assertThrows(IllegalArgumentException.class, () -> adminService.updateUser(user.getId(), request));
    }
}
