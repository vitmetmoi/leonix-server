package com.example.myapp.features.wallet.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentResponse {
    private String paymentId;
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
    private String referenceCode;
    private String transactionDate;
    private String gatewayTransactionId;
    private String description;
    private LocalDateTime paidAt;
    private LocalDateTime expiredAt;
    private LocalDateTime createdAt;
    private LocalDateTime serverTime;

    @JsonProperty("amount")
    public BigDecimal getAmountAlias() {
        return amountVnd;
    }

    @JsonProperty("qrCodeUrl")
    public String getQrCodeUrlAlias() {
        return qrUrl;
    }

    @JsonProperty("transferCode")
    public String getTransferCodeAlias() {
        return transferContent;
    }

    @JsonProperty("bankName")
    public String getBankNameAlias() {
        return bankCode;
    }
}
