package com.example.myapp.features.mail;

import com.resend.Resend;
import com.resend.core.exception.ResendException;
import com.resend.services.emails.model.CreateEmailOptions;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailService {

    private final Resend resend;

    @Value("${resend.from-email:noreply@leonixstudio.com}")
    private String fromEmail;

    @Value("${resend.from-name:Leonix Studio / LeoNix}")
    private String fromName;

    @Value("${app.frontend-url:http://localhost:3000}")
    private String frontendUrl;

    public void sendWelcomeEmail(String toEmail, String fullName) {
        log.info("Preparing welcome email for recipient: {}", toEmail);
        try {
            String displayName = (fullName != null && !fullName.isBlank()) ? fullName : "bạn";
            String htmlContent = """
                <div style="font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 24px; border: 1px solid #e5e1d7; border-radius: 12px; background-color: #f9f5ec; color: #102a32;">
                    <h2 style="color: #025066; margin-bottom: 16px;">Chào mừng %s đến với Studio!</h2>
                    <p style="font-size: 15px; line-height: 1.6; color: #495c62;">
                        Chúc mừng bạn đã tạo tài khoản thành công tại <strong>LeoNix / Leonix Studio</strong> — Xưởng sáng tạo video AI & hình ảnh cinematic hàng đầu.
                    </p>
                    <div style="margin: 24px 0; padding: 16px; background-color: #ffffff; border-radius: 8px; border: 1px solid #d3cdc1;">
                        <p style="margin: 0; font-size: 14px; color: #102a32;"><strong>Email đăng nhập:</strong> %s</p>
                        <p style="margin: 8px 0 0; font-size: 14px; color: #102a32;"><strong>Tài khoản:</strong> Thành viên tiêu chuẩn (Đã tặng credit khởi động)</p>
                    </div>
                    <p style="font-size: 14px; line-height: 1.6; color: #495c62;">
                        Hãy bắt đầu trải nghiệm dựng video prompt 5 lớp, tạo ảnh AI và quản lý workspace dự án ngay bây giờ.
                    </p>
                    <div style="text-align: center; margin: 30px 0;">
                        <a href="http://localhost:3000/login" style="background-color: #025066; color: #ffffff; padding: 12px 28px; text-decoration: none; font-weight: bold; border-radius: 8px; display: inline-block;">
                            Bắt đầu sáng tạo ngay
                        </a>
                    </div>
                    <hr style="border: none; border-top: 1px solid #e5e1d7; margin: 24px 0;" />
                    <p style="font-size: 12px; color: #5a696e; text-align: center;">
                        © 2026 Leonix Studio · LeoNix Studio. Email này được gửi tự động, vui lòng không phản hồi trực tiếp.
                    </p>
                </div>
            """.formatted(HtmlUtils.htmlEscape(displayName), HtmlUtils.htmlEscape(toEmail));

            dispatchEmail(toEmail, "Chào mừng bạn gia nhập LeoNix / Leonix Studio!", htmlContent);
            log.info("Welcome email sent successfully to '{}'", toEmail);
        } catch (Exception e) {
            log.warn("Could not dispatch welcome email to '{}': {}", toEmail, e.getMessage());
        }
    }

    public void sendPaymentConfirmationEmail(String toEmail,
                                             String fullName,
                                             BigDecimal amountVnd,
                                             BigDecimal credits,
                                             String paymentId,
                                             String transferContent,
                                             LocalDateTime paidAt,
                                             BigDecimal newBalance) {
        log.info("Preparing payment confirmation email for recipient: {}, paymentId: {}", toEmail, paymentId);
        try {
            String displayName = (fullName != null && !fullName.isBlank()) ? fullName : "bạn";
            String safePaymentId = HtmlUtils.htmlEscape(paymentId != null ? paymentId : "-");
            String safeTransferContent = HtmlUtils.htmlEscape(transferContent != null ? transferContent : "-");
            String paidAtText = paidAt != null
                    ? paidAt.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
                    : "-";
            String htmlContent = """
                <div style="font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 24px; border: 1px solid #e5e1d7; border-radius: 12px; background-color: #f9f5ec; color: #102a32;">
                    <h2 style="color: #025066; margin-bottom: 16px;">Nạp tiền thành công, %s!</h2>
                    <p style="font-size: 15px; line-height: 1.6; color: #495c62;">
                        Giao dịch nạp tiền vào ví LeoNix / Leonix Studio của bạn đã được xác nhận thành công.
                    </p>
                    <div style="margin: 24px 0; padding: 16px; background-color: #ffffff; border-radius: 8px; border: 1px solid #d3cdc1;">
                        <p style="margin: 0; font-size: 14px; color: #102a32;"><strong>Số tiền:</strong> %s VND</p>
                        <p style="margin: 8px 0 0; font-size: 14px; color: #102a32;"><strong>Credit đã cộng:</strong> %s</p>
                        <p style="margin: 8px 0 0; font-size: 14px; color: #102a32;"><strong>Số dư mới:</strong> %s credit</p>
                        <p style="margin: 8px 0 0; font-size: 14px; color: #102a32;"><strong>Mã giao dịch:</strong> %s</p>
                        <p style="margin: 8px 0 0; font-size: 14px; color: #102a32;"><strong>Nội dung chuyển khoản:</strong> %s</p>
                        <p style="margin: 8px 0 0; font-size: 14px; color: #102a32;"><strong>Thời gian:</strong> %s</p>
                    </div>
                    <p style="font-size: 14px; line-height: 1.6; color: #495c62;">
                        Bạn có thể tiếp tục sử dụng credit cho các tính năng AI trên LeoNix Studio.
                    </p>
                    <div style="text-align: center; margin: 30px 0;">
                        <a href="%s/dashboard" style="background-color: #025066; color: #ffffff; padding: 12px 28px; text-decoration: none; font-weight: bold; border-radius: 8px; display: inline-block;">
                            Mở LeoNix Studio
                        </a>
                    </div>
                    <hr style="border: none; border-top: 1px solid #e5e1d7; margin: 24px 0;" />
                    <p style="font-size: 12px; color: #5a696e; text-align: center;">
                        Email này được gửi tự động, vui lòng không phản hồi trực tiếp.
                    </p>
                </div>
            """.formatted(
                    HtmlUtils.htmlEscape(displayName),
                    formatAmount(amountVnd),
                    formatAmount(credits),
                    formatAmount(newBalance),
                    safePaymentId,
                    safeTransferContent,
                    HtmlUtils.htmlEscape(paidAtText),
                    HtmlUtils.htmlEscape(frontendUrl != null ? frontendUrl.replaceAll("/+$", "") : "http://localhost:3000"));

            dispatchEmail(toEmail, "Nạp tiền thành công - LeoNix / Leonix Studio", htmlContent);
            log.info("Payment confirmation email sent successfully to '{}', paymentId: {}", toEmail, paymentId);
        } catch (Exception e) {
            log.warn("Could not dispatch payment confirmation email to '{}', paymentId: {}: {}",
                    toEmail, paymentId, e.getMessage());
        }
    }

    private String formatAmount(BigDecimal value) {
        BigDecimal safeValue = value != null ? value : BigDecimal.ZERO;
        return NumberFormat.getNumberInstance(Locale.US)
                .format(safeValue.setScale(0, RoundingMode.HALF_UP).longValue());
    }

    public void sendCustomEmail(String toEmail, String fullName, String subject, String body) {
        log.info("Preparing custom email for recipient: {}", toEmail);
        try {
            String displayName = (fullName != null && !fullName.isBlank()) ? fullName : "bạn";
            String safeBody = HtmlUtils.htmlEscape(body != null ? body.trim() : "")
                    .replace("\r\n", "\n")
                    .replace("\n", "<br />");
            String htmlContent = """
                <div style="font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 24px; border: 1px solid #e5e1d7; border-radius: 12px; background-color: #f9f5ec; color: #102a32;">
                    <h2 style="color: #025066; margin-bottom: 16px;">Xin chào %s,</h2>
                    <div style="font-size: 15px; line-height: 1.7; color: #495c62;">%s</div>
                    <hr style="border: none; border-top: 1px solid #e5e1d7; margin: 24px 0;" />
                    <p style="font-size: 12px; color: #5a696e; text-align: center;">
                        Email được gửi từ Leonix Studio / LeoNix.
                    </p>
                </div>
            """.formatted(HtmlUtils.htmlEscape(displayName), safeBody);

            dispatchEmail(toEmail, subject.trim(), htmlContent);
            log.info("Custom email sent successfully to '{}'", toEmail);
        } catch (Exception e) {
            log.error("Failed to send custom email to '{}': {}", toEmail, e.getMessage(), e);
            throw new IllegalStateException("Không thể gửi email đến người dùng", e);
        }
    }

    public void sendForgotPasswordEmail(String toEmail, String resetLink) {
        log.info("Preparing forgot password email for recipient: {}", toEmail);
        try {
            String escapedLink = HtmlUtils.htmlEscape(resetLink);

            String htmlContent = """
                <div style="font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 24px; border: 1px solid #e5e1d7; border-radius: 12px; background-color: #f9f5ec; color: #102a32;">
                    <h2 style="color: #025066; margin-bottom: 16px;">Yêu cầu đặt lại mật khẩu</h2>
                    <p style="font-size: 15px; line-height: 1.6; color: #495c62;">
                        Chúng tôi đã nhận được yêu cầu đặt lại mật khẩu cho tài khoản <strong>LeoNix / Leonix Studio</strong> gắn với email <strong>%s</strong>.
                    </p>
                    <p style="font-size: 14px; line-height: 1.6; color: #495c62;">
                        Vui lòng nhấn vào nút bên dưới để tạo mật khẩu mới. Đường dẫn sẽ hết hạn sau <strong>30 phút</strong>.
                    </p>
                    <div style="text-align: center; margin: 28px 0;">
                        <a href="%s" style="background-color: #025066; color: #ffffff; padding: 12px 28px; text-decoration: none; font-weight: bold; border-radius: 8px; display: inline-block;">
                            Đặt lại mật khẩu ngay
                        </a>
                    </div>
                    <p style="font-size: 13px; color: #5a696e; word-break: break-all;">
                        Hoặc sao chép đường dẫn sau vào trình duyệt: <a href="%s" style="color: #025066;">%s</a>
                    </p>
                    <hr style="border: none; border-top: 1px solid #e5e1d7; margin: 24px 0;" />
                    <p style="font-size: 12px; color: #5a696e; text-align: center;">
                        Nếu bạn không yêu cầu thay đổi mật khẩu, hãy bỏ qua email này để bảo vệ tài khoản của bạn.
                    </p>
                </div>
            """.formatted(HtmlUtils.htmlEscape(toEmail), escapedLink, escapedLink, escapedLink);

            dispatchEmail(toEmail, "Đặt lại mật khẩu - LeoNix / Leonix Studio", htmlContent);
            log.info("Forgot password email sent successfully to '{}'", toEmail);
        } catch (Exception e) {
            log.error("Failed to send forgot password email to '{}': {}", toEmail, e.getMessage(), e);
            throw new IllegalStateException("Không thể gửi email khôi phục mật khẩu. Vui lòng thử lại sau.", e);
        }
    }

    private void dispatchEmail(String toEmail, String subject, String htmlContent) throws ResendException {
        CreateEmailOptions params = CreateEmailOptions.builder()
                .from(buildSender())
                .to(toEmail)
                .subject(subject)
                .html(htmlContent)
                .build();

        resend.emails().send(params);
    }

    private String buildSender() {
        if (fromName == null || fromName.isBlank()) {
            return fromEmail;
        }
        return "%s <%s>".formatted(fromName, fromEmail);
    }
}
