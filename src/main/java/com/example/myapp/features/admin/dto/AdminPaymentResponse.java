package com.example.myapp.features.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminPaymentResponse {
    private Long id;
    private String paymentId;
    private Long userId;
    private String userEmail;
    private BigDecimal amountVnd;
    private BigDecimal credits;
    private String paymentMethod;
    private String transferContent;
    private String bankCode;
    private String accountNumber;
    private String accountName;
    private String qrUrl;
    private String status;
    private Long sepayId;
    private String gateway;
    private String code;
    private String referenceCode;
    private String transferType;
    private BigDecimal accumulated;
    private String subAccount;
    private String transactionDate;
    private String gatewayTransactionId;
    private String rawContent;
    private String description;
    private LocalDateTime paidAt;
    private LocalDateTime expiredAt;
    private LocalDateTime createdAt;
}
