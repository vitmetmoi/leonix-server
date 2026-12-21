package com.example.myapp.features.admin.dto;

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
public class AdminBulkUpdateModelsResponse {
    private int modelsUpdated;
    private int modelsNotFound;
    private int capabilitiesUpdated;
    private int pricingUpdated;
    @Builder.Default
    private List<String> notFoundIds = new ArrayList<>();
}
