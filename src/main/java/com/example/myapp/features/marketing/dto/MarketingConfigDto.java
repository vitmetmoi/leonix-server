package com.example.myapp.features.marketing.dto;

import lombok.*;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MarketingConfigDto {
    private BigDecimal bannerBriefCost;
    private BigDecimal threadCaptionCost;
    private BigDecimal phongcachSceneCost;
    private BigDecimal voiceEmotionCost;
    private String bannerRecommendedModelId;
    private boolean pexelsConfigured;
    private boolean ffmpegAvailable;
    private boolean sttConfigured;
    private BigDecimal sttCostPerMinute;
}
