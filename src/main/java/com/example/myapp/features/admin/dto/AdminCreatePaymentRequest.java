package com.example.myapp.features.admin.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminCreatePaymentRequest {
    private Long userId;
    private String userEmail;

    @NotNull(message = "Số tiền VNĐ không được để trống")
    @DecimalMin(value = "1000.00", message = "Số tiền nạp tối thiểu là 1.000 VNĐ")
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
