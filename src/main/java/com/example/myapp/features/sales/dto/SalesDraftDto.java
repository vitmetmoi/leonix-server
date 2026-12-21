package com.example.myapp.features.sales.dto;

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
public class SalesDraftDto {
    private Long projectId;
    private String sourceTab;
    private List<String> productImages;
    private List<String> contextImages;
    private String productName;
    private String productUrl;
    private String sellingPrice;
    private String originalPrice;
    private String uspText;
    private String ctaText;
    private String scriptStyle;
    private String templateId;
    private Integer sceneCount;
    private String voiceId;
    private Map<String, Object> musicTrack;
    private Double bgmVolume;
    private String modelId;
    private String duration;
    private String resolution;
    private String aspectRatio;
}
