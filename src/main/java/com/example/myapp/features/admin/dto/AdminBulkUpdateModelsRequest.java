package com.example.myapp.features.admin.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;

import java.math.BigDecimal;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminBulkUpdateModelsRequest {

    @NotEmpty(message = "Danh sách modelIds không được để trống")
    @Builder.Default
    private List<String> modelIds = new ArrayList<>();

    private Long dispatchGroupId;

    @Builder.Default
    private Boolean clearDispatchGroup = false;

    private Boolean isActive;

    private Boolean isMaintenance;

    private String provider;

    private String serviceType;

    private String avatarUrl;

    @Builder.Default
    private Boolean clearAvatarUrl = false;

    @DecimalMin(value = "0.01", message = "Hệ số giá bán phải lớn hơn 0")
    private BigDecimal sellPriceMarkup;
}
