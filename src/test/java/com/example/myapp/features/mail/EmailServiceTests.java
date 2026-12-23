package com.example.myapp.features.mail;

import com.resend.Resend;
import com.resend.core.exception.ResendException;
import com.resend.services.emails.Emails;
import com.resend.services.emails.model.CreateEmailOptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class EmailServiceTests {

    @Mock
    private Resend resend;

    @Mock
    private Emails emails;

    private EmailService emailService;

    @BeforeEach
    void setUp() {
        Mockito.when(resend.emails()).thenReturn(emails);
        emailService = new EmailService(resend);
        ReflectionTestUtils.setField(emailService, "fromEmail", "noreply@example.com");
        ReflectionTestUtils.setField(emailService, "fromName", "LeoNix Test");
        ReflectionTestUtils.setField(emailService, "frontendUrl", "https://leonixstudio.com");
    }

    @Test
    void sendsWelcomeEmailThroughResend() throws Exception {
        assertDoesNotThrow(() -> emailService.sendWelcomeEmail("alice@example.com", "Alice"));

        ArgumentCaptor<CreateEmailOptions> optionsCaptor = ArgumentCaptor.forClass(CreateEmailOptions.class);
        verify(emails).send(optionsCaptor.capture());
        CreateEmailOptions options = optionsCaptor.getValue();
        org.junit.jupiter.api.Assertions.assertEquals("LeoNix Test <noreply@example.com>", options.getFrom());
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of("alice@example.com"), options.getTo());
        org.junit.jupiter.api.Assertions.assertEquals("Chào mừng bạn gia nhập LeoNix / Leonix Studio!", options.getSubject());
        org.junit.jupiter.api.Assertions.assertTrue(options.getHtml().contains("Alice"));
    }

    @Test
    void sendsPaymentConfirmationWithTransactionDetails() throws Exception {
        emailService.sendPaymentConfirmationEmail(
                "alice@example.com",
                "Alice",
                new java.math.BigDecimal("125000.00"),
                new java.math.BigDecimal("125000.00"),
                "pay_123",
                "LN42XABC123",
                java.time.LocalDateTime.of(2026, 12, 10, 18, 30),
                new java.math.BigDecimal("137500.00"));

        ArgumentCaptor<CreateEmailOptions> optionsCaptor = ArgumentCaptor.forClass(CreateEmailOptions.class);
        verify(emails).send(optionsCaptor.capture());
        CreateEmailOptions options = optionsCaptor.getValue();
        org.junit.jupiter.api.Assertions.assertEquals("Nạp tiền thành công - LeoNix / Leonix Studio", options.getSubject());
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of("alice@example.com"), options.getTo());
        org.junit.jupiter.api.Assertions.assertTrue(options.getHtml().contains("125,000 VND"));
        org.junit.jupiter.api.Assertions.assertTrue(options.getHtml().contains("137,500 credit"));
        org.junit.jupiter.api.Assertions.assertTrue(options.getHtml().contains("pay_123"));
        org.junit.jupiter.api.Assertions.assertTrue(options.getHtml().contains("LN42XABC123"));
        org.junit.jupiter.api.Assertions.assertTrue(options.getHtml().contains("https://leonixstudio.com/dashboard"));
    }

    @Test
    void sendsCustomEmailAsEscapedHtml() throws Exception {
        emailService.sendCustomEmail(
                "alice@example.com",
                "Alice",
                "Thông báo <quan trọng>",
                "Dòng một\n<script>alert('x')</script>");

        ArgumentCaptor<CreateEmailOptions> optionsCaptor = ArgumentCaptor.forClass(CreateEmailOptions.class);
        verify(emails).send(optionsCaptor.capture());
        CreateEmailOptions options = optionsCaptor.getValue();
        org.junit.jupiter.api.Assertions.assertEquals("Thông báo <quan trọng>", options.getSubject());
        org.junit.jupiter.api.Assertions.assertTrue(options.getHtml().contains("D&ograve;ng một"));
        org.junit.jupiter.api.Assertions.assertTrue(options.getHtml().contains("&lt;script&gt;"));
        org.junit.jupiter.api.Assertions.assertTrue(options.getHtml().contains("alert"));
        org.junit.jupiter.api.Assertions.assertFalse(options.getHtml().contains("<script>"));
    }

    @Test
    void wrapsResendFailureWhenSendingPasswordResetEmail() throws Exception {
        doThrow(new ResendException("Resend unavailable"))
                .when(emails).send(any(CreateEmailOptions.class));

        assertThrows(IllegalStateException.class,
                () -> emailService.sendForgotPasswordEmail(
                        "alice@example.com",
                        "https://leonixstudio.com/reset-password?token=test"));
    }
}
