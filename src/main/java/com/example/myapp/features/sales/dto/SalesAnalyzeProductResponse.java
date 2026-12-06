package com.example.myapp.features.sales.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SalesAnalyzeProductResponse {
    private String platform;
    private String productName;
    private String normalizedUrl;
    private List<String> extractedImages;
    private String note;
}
