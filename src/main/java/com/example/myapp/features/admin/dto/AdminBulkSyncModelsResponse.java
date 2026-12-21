package com.example.myapp.features.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminBulkSyncModelsResponse {
    private int modelsCreated;
    private int modelsUpdated;
    private int modelsSkipped;
    private int capabilitiesSynced;
    private int pricingCreated;
    private int pricingUpdated;
    private int pricingSkipped;
    private int totalModelsProcessed;
    private int totalPricingProcessed;
}
