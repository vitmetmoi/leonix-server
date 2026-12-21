package com.example.myapp.features.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminUpstreamFetchResponse {
    private String sourceUrl;
    private int modelsCount;
    private int pricingCount;
    private int newModelsCount;
    private int existingModelsCount;
    private Map<String, Integer> modelsByType;
    private List<UpstreamModelItem> models;
    private List<UpstreamPricingItem> pricing;
}
