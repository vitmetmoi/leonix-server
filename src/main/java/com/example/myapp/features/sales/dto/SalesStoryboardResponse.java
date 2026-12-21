package com.example.myapp.features.sales.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SalesStoryboardResponse {
    private Long id;
    private String storyboardUuid;
    private Long projectId;
    private String projectName;
    private String productName;
    private String productUrl;
    private List<String> productImages;
    private List<String> contextImages;
    private String sellingPrice;
    private String originalPrice;
    private String uspText;
    private String scriptStyle;
    private String templateId;
    private String templateTitle;
    private Integer sceneCount;
    private String voiceId;
    private Map<String, Object> musicTrack;
    private Double bgmVolume;
    private String finalVideoUrl;
    private String finalVideoError;
    private Boolean ffmpegAvailable;
    private String videoModelId;
    private String videoModelName;
    private String duration;
    private String resolution;
    private String aspectRatio;
    private String hookHeadline;
    private String generatedBy;
    private String aiNote;
    private List<SalesSceneDto> scenes;
    private BigDecimal estimatedCost;
    private BigDecimal availableBalance;
    private String status;

    // 6-step Pipeline fields
    private String currentStep;
    private String selectedConceptId;
    private List<SalesConceptDto> concepts;
    private SalesTvcSettingsDto tvcSettings;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
