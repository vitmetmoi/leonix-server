package com.example.myapp.features.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminBulkSyncModelsRequest {

    @Builder.Default
    private List<UpstreamModelItem> models = new ArrayList<>();

    @Builder.Default
    private List<UpstreamPricingItem> pricing = new ArrayList<>();

    @Builder.Default
    private String defaultProvider = "jencastudio";

    private Long defaultDispatchGroupId;

    @Builder.Default
    private BigDecimal sellPriceMultiplier = BigDecimal.ONE;

    @Builder.Default
    private Boolean storeUpstreamSellAsCostPrice = true;

    @Builder.Default
    private Boolean updateExistingModels = true;

    @Builder.Default
    private Boolean updateExistingPricing = true;

    @Builder.Default
    private Boolean replaceModelPricing = false;
}
