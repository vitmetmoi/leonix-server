package com.example.myapp.features.wallet.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentConfigResponse {
    private String bankCode;
    private String accountNumber;
    private String accountName;
    private int expireMinutes;
    private boolean sepayWebhookConfigured;
}
