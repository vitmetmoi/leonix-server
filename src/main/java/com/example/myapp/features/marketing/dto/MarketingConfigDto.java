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
    private BigDecimal phongcachScriptCost;
    private BigDecimal voiceEmotionCost;
    private String bannerRecommendedModelId;
    private boolean pexelsConfigured;
    private boolean ffmpegAvailable;
    private boolean sttConfigured;
    private BigDecimal sttCostPerMinute;
    private boolean phongcachActive;
    private boolean bannerActive;
    private boolean threadActive;
    private boolean threadImportEnabled;
    private boolean threadSpeechNormLlmEnabled;
    private boolean facelessActive;
    private int facelessMaxScriptChars;
    private int facelessSegmentMaxChars;
    private boolean facelessServerRenderEnabled;
    private boolean facelessAiAssistEnabled;
    private BigDecimal facelessScriptCost;
    private boolean salesActive;
    private String salesDefaultVideoModelId;
    private String salesDefaultImageModelId;
    private String salesVoiceModelId;
    private int salesMaxScenes;
}
