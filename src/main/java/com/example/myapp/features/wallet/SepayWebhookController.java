package com.example.myapp.features.wallet;

import com.example.myapp.features.wallet.dto.PaymentResponse;
import com.example.myapp.features.wallet.dto.SepayWebhookRequest;
import com.example.myapp.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

/**
 * SePay webhook receiver modeled on AgentShop247's WebhookController.
 * Accepts POST /api/webhooks/sepay and POST /api/wallet/webhook/sepay with header:
 * Authorization: Apikey <SEPAY_API_KEY>
 */
@RestController
@RequiredArgsConstructor
@Slf4j
public class SepayWebhookController {

    private final WalletService walletService;

    @Value("${app.payment.sepay-api-key:}")
    private String sepayApiKey;

    @PostMapping({"/webhooks/sepay", "/wallet/webhook/sepay"})
    public ResponseEntity<ApiResponse<PaymentResponse>> handleSepayWebhook(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody SepayWebhookRequest request
    ) {
        if (!StringUtils.hasText(sepayApiKey)) {
            log.error("SePay webhook secret (app.payment.sepay-api-key) is not configured");
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ApiResponse.error("Webhook receiver is not configured"));
        }

        if (authorization == null || !authorization.startsWith("Apikey ")) {
            log.warn("SePay webhook rejected: missing or invalid Authorization header");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("Unauthorized"));
        }

        String providedKey = authorization.substring("Apikey ".length()).trim();
        if (!sepayApiKey.trim().equals(providedKey)) {
            log.warn("SePay webhook rejected: invalid API key");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("Invalid API key"));
        }

        try {
            PaymentResponse response = walletService.processSepayWebhook(request);
            return ResponseEntity.ok(ApiResponse.success("Xử lý webhook SePay thành công", response));
        } catch (IllegalArgumentException e) {
            log.warn("SePay webhook processing failed: {}", e.getMessage());
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }
}
