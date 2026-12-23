package com.example.myapp.features.admin;

import com.example.myapp.config.jwt.JwtUtils;
import com.example.myapp.features.admin.dto.AdminSendEmailRequest;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.auth.UserRepository;
import com.example.myapp.features.mail.EmailService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminEmailManagementTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtUtils jwtUtils;

    @Autowired
    private AdminService adminService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockBean
    private EmailService emailService;

    @Test
    void sendsCustomEmailToSelectedUsersAndReportsMissingIds() {
        User first = createUser("first");
        User second = createUser("second");

        var result = adminService.sendEmail(AdminSendEmailRequest.builder()
                .userIds(List.of(first.getId(), second.getId(), 999999L, first.getId()))
                .subject("Thông báo hệ thống")
                .body("Nội dung cập nhật")
                .build());

        assertEquals(3, result.getRequestedCount());
        assertEquals(2, result.getSentCount());
        assertEquals(1, result.getFailedCount());
        assertEquals(List.of("userId=999999"), result.getFailedRecipients());
        verify(emailService).sendCustomEmail(eq(first.getEmail()), eq(first.getFullName()), eq("Thông báo hệ thống"), eq("Nội dung cập nhật"));
        verify(emailService).sendCustomEmail(eq(second.getEmail()), eq(second.getFullName()), eq("Thông báo hệ thống"), eq("Nội dung cập nhật"));
    }

    @Test
    void countsProviderFailureWithoutStoppingOtherRecipients() {
        User first = createUser("provider-failure");
        User second = createUser("provider-success");
        org.mockito.Mockito.doThrow(new IllegalStateException("Resend unavailable"))
                .when(emailService)
                .sendCustomEmail(eq(first.getEmail()), eq(first.getFullName()), eq("Subject"), eq("Body"));

        var result = adminService.sendEmail(AdminSendEmailRequest.builder()
                .userIds(List.of(first.getId(), second.getId()))
                .subject("Subject")
                .body("Body")
                .build());

        assertEquals(2, result.getRequestedCount());
        assertEquals(1, result.getSentCount());
        assertEquals(1, result.getFailedCount());
        assertEquals(List.of(first.getEmail()), result.getFailedRecipients());
        verify(emailService, times(1)).sendCustomEmail(eq(second.getEmail()), eq(second.getFullName()), eq("Subject"), eq("Body"));
    }

    @Test
    void customEmailEndpointRequiresAdminRole() throws Exception {
        User user = createUser("regular-endpoint");
        String token = jwtUtils.generateToken(user.getEmail(), Map.of());

        mockMvc.perform(post("/admin/emails/send")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userIds\":[" + user.getId() + "],\"subject\":\"Subject\",\"body\":\"Body\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));
    }

    private User createUser(String prefix) {
        return userRepository.save(User.builder()
                .email(prefix + "_" + UUID.randomUUID() + "@example.com")
                .password(passwordEncoder.encode("password"))
                .fullName(prefix + " user")
                .role("USER")
                .status("ACTIVE")
                .build());
    }
}
