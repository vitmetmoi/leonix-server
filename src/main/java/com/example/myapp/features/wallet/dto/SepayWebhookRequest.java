package com.example.myapp.features.wallet.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Official SePay webhook JSON payload matching https://docs.sepay.vn.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SepayWebhookRequest {
    private Long id;
    private String gateway;
    private String transactionDate;
    private String accountNumber;
    private String code;
    private String content;
    private String transferType;
    private Double transferAmount;
    private Double accumulated;
    private String subAccount;
    private String referenceCode;
    private String description;
}
