package com.example.myapp.features.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminUpdatePaymentRequest {
    private BigDecimal amountVnd;
    private BigDecimal credits;
    private String paymentMethod;
    private String transferContent;
    private String status;
    private String bankCode;
    private String accountNumber;
    private String accountName;
    private String gateway;
    private String referenceCode;
    private Long sepayId;
    private String description;
}
