package com.example.myapp.features.sales.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class AdminSalesDtos {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminSalesConfigResponse {
        private String modelId;
        private String modelName;
        private String provider;
        private String serviceType;
        private Long dispatchGroupId;
        private String dispatchGroupCode;
        private String dispatchGroupName;
        private Integer activeUpstreamsCount;
        private Boolean modelExists;
        private Boolean modelActive;
        private Boolean modelMaintenance;
        private Boolean inheritedFromScripts;

        private Double temperature;
        private Integer maxTokens;
        private Integer timeoutMs;
        private String systemPromptExtra;

        private String defaultVideoModelId;
        private String defaultImageModelId;
        private String voiceModelId;
        private Integer maxScenes;
        private Boolean isActive;
        private LocalDateTime updatedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminSalesConfigRequest {
        @NotBlank(message = "Vui lòng chọn AI Model viết kịch bản từ AI Models & Gateway")
        private String modelId;

        private Double temperature;
        private Integer maxTokens;
        private Integer timeoutMs;
        private String systemPromptExtra;

        private String defaultVideoModelId;
        private String defaultImageModelId;
        private String voiceModelId;
        private Integer maxScenes;
        private Boolean isActive;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminSalesTestRequest {
        private String productName;
        private String sellingPrice;
        private String uspText;
        private String scriptStyle;
        private Integer sceneCount;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminSalesTestResponse {
        private String modelId;
        private String provider;
        private String upstreamName;
        private Long durationMs;
        private Boolean validJson;
        private String hookHeadline;
        private Integer sceneCount;
        private String rawPreview;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminSalesStoryboardItem {
        private String storyboardUuid;
        private String userEmail;
        private String productName;
        private String productUrl;
        private String scriptStyle;
        private String templateId;
        private String templateTitle;
        private Integer sceneCount;
        private String videoModelId;
        private String videoModelName;
        private String voiceId;
        private String duration;
        private String resolution;
        private String aspectRatio;
        private String generatedBy;
        private String status;
        private String currentStep;
        private BigDecimal estimatedCost;
        private String hookHeadline;
        private String aiNote;
        private String finalVideoUrl;
        private String finalVideoError;
        private String scenesJson;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminSalesStoryboardsPage {
        private List<AdminSalesStoryboardItem> items;
        private long totalItems;
        private int totalPages;
        private int page;
        private int size;

        private long totalStoryboards;
        private long renderingCount;
        private long completedCount;
        private long failedCount;
        private long draftCount;
    }
}
