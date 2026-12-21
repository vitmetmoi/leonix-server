package com.example.myapp.features.wallet;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.wallet.dto.*;
import com.example.myapp.shared.dto.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/wallet")
@RequiredArgsConstructor
@Slf4j
public class WalletController {

    private final WalletService walletService;
    private final AuthService authService;

    @Value("${app.payment.sepay-api-key:}")
    private String sepayApiKey;

    @GetMapping("/config")
    public ResponseEntity<ApiResponse<PaymentConfigResponse>> getPaymentConfig() {
        return ResponseEntity.ok(ApiResponse.success(walletService.getPaymentConfig()));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<WalletResponse>> getWallet() {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(walletService.getWalletResponse(user)));
    }

    @PostMapping("/deposit")
    public ResponseEntity<ApiResponse<PaymentResponse>> createDeposit(@Valid @RequestBody DepositCreateRequest request) {
        User user = authService.getCurrentUser();
        PaymentResponse response = walletService.createDeposit(user, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Tạo đơn nạp tiền VietQR SePay thành công", response));
    }

    @GetMapping("/payments")
    public ResponseEntity<ApiResponse<List<PaymentResponse>>> listPayments(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        User user = authService.getCurrentUser();
        int safeSize = Math.max(1, Math.min(100, size));
        return ResponseEntity.ok(ApiResponse.success(
                walletService.listUserPayments(user, PageRequest.of(Math.max(0, page), safeSize))
        ));
    }

    @GetMapping({"/payments/{paymentId}", "/deposit/{paymentId}"})
    public ResponseEntity<ApiResponse<PaymentResponse>> getPayment(@PathVariable String paymentId) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(walletService.getPaymentForUser(user, paymentId)));
    }

    @PostMapping("/payments/{paymentId}/cancel")
    public ResponseEntity<ApiResponse<PaymentResponse>> cancelPayment(@PathVariable String paymentId) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                "Đã hủy đơn nạp tiền", walletService.cancelPayment(user, paymentId)
        ));
    }

    @GetMapping("/transactions")
    public ResponseEntity<ApiResponse<List<TransactionResponse>>> getTransactions(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                walletService.listTransactions(user, PageRequest.of(Math.max(0, page), Math.max(1, Math.min(100, size))))
        ));
    }

    @PostMapping("/webhook")
    public ResponseEntity<ApiResponse<PaymentResponse>> handleLegacyWebhook(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody WebhookPaymentRequest request
    ) {
        if (!StringUtils.hasText(sepayApiKey)) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ApiResponse.error("Webhook receiver is not configured"));
        }
        if (authorization == null || !authorization.startsWith("Apikey ")
                || !sepayApiKey.trim().equals(authorization.substring("Apikey ".length()).trim())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("Unauthorized"));
        }
        PaymentResponse response = walletService.processWebhook(request);
        return ResponseEntity.ok(ApiResponse.success("Xử lý webhook thành công", response));
    }
}
