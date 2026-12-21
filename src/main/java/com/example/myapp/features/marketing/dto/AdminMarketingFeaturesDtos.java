package com.example.myapp.features.marketing.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class AdminMarketingFeaturesDtos {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminGatewayLlmSummary {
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
    }

    // ---------- Banner (/studio/banner) ----------
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminBannerConfigResponse {
        private AdminGatewayLlmSummary gateway;
        private Double temperature;
        private Integer maxTokens;
        private Integer timeoutMs;
        private String systemPromptExtra;
        private BigDecimal briefCost;
        private String recommendedImageModelId;
        private Boolean isActive;
        private LocalDateTime updatedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminBannerConfigRequest {
        @NotBlank(message = "Vui lòng chọn AI Model từ AI Models & Gateway")
        private String modelId;

        @DecimalMin(value = "0.0", message = "Chi phí không được âm")
        private BigDecimal briefCost;

        private Double temperature;
        private Integer maxTokens;
        private Integer timeoutMs;
        private String systemPromptExtra;
        private String recommendedImageModelId;
        private Boolean isActive;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminBannerTestRequest {
        private String product;
        private String brand;
        private String notes;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminBannerTestResponse {
        private String modelId;
        private String provider;
        private String upstreamName;
        private Long durationMs;
        private Boolean validJson;
        private String caption;
        private List<String> hashtags;
        private String visualDesignPrompt;
        private String rawPreview;
    }

    // ---------- Thread (/studio/thread) ----------
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminThreadConfigResponse {
        private AdminGatewayLlmSummary gateway;
        private Double temperature;
        private Integer maxTokens;
        private Integer timeoutMs;
        private String promptExtra;
        private BigDecimal threadCaptionCost;
        private Boolean importEnabled;
        private Boolean speechNormLlmEnabled;
        private Boolean isActive;
        private Boolean pexelsConfigured;
        private String pexelsKeyMasked;
        private Boolean ffmpegAvailable;
        private LocalDateTime updatedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminThreadConfigRequest {
        @NotBlank(message = "Vui lòng chọn AI Model từ AI Models & Gateway")
        private String modelId;

        @DecimalMin(value = "0.0", message = "Chi phí không được âm")
        private BigDecimal threadCaptionCost;

        private Double temperature;
        private Integer maxTokens;
        private Integer timeoutMs;
        private String promptExtra;
        private Boolean importEnabled;
        private Boolean speechNormLlmEnabled;
        private Boolean isActive;
        private String pexelsApiKey;
        private Boolean clearPexelsKey;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminThreadTestRequest {
        private String sampleText;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminThreadTestResponse {
        private String modelId;
        private String provider;
        private String upstreamName;
        private Long durationMs;
        private List<String> normalizedTexts;
        private String caption;
        private String rawPreview;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminThreadScrapeTestResponse {
        private String url;
        private String username;
        private String mainText;
        private Integer replyCount;
        private Integer imageCount;
        private List<String> warnings;
    }

    // ---------- Faceless (/studio/faceless) ----------
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminFacelessConfigResponse {
        private Integer maxScriptChars;
        private Integer segmentMaxChars;
        private Boolean serverRenderEnabled;
        private Boolean aiAssistEnabled;
        private AdminGatewayLlmSummary gateway;
        private Double temperature;
        private Integer maxTokens;
        private Integer timeoutMs;
        private BigDecimal scriptCost;
        private String promptExtra;
        private BigDecimal voiceEmotionCost;
        private Boolean isActive;

        private Boolean pexelsConfigured;
        private String pexelsKeyMasked;
        private Boolean ffmpegAvailable;
        private Long activeDraftsCount;
        private Long activeVoicesCount;
        private Long activeMusicCount;
        private LocalDateTime updatedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminFacelessConfigRequest {
        private Integer maxScriptChars;
        private Integer segmentMaxChars;
        private Boolean serverRenderEnabled;
        private Boolean aiAssistEnabled;
        private String modelId;
        private Double temperature;
        private Integer maxTokens;
        private Integer timeoutMs;

        @DecimalMin(value = "0.0", message = "Chi phí không được âm")
        private BigDecimal scriptCost;

        private String promptExtra;

        @DecimalMin(value = "0.0", message = "Chi phí không được âm")
        private BigDecimal voiceEmotionCost;

        private Boolean isActive;
        private String pexelsApiKey;
        private Boolean clearPexelsKey;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminFacelessTestRequest {
        private String topic;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminFacelessTestResponse {
        private String modelId;
        private String provider;
        private String upstreamName;
        private Long durationMs;
        private Integer charCount;
        private String scriptPreview;
    }

    // ---------- Shared Runs & Pexels Test ----------
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminMarketingRunItem {
        private String runUuid;
        private String userEmail;
        private String kind;
        private String status;
        private String stage;
        private BigDecimal costCredits;
        private Boolean refunded;
        private String errorMessage;
        private String inputSummary;
        private String resultSummary;
        private String rawResultJson;
        private LocalDateTime createdAt;
        private LocalDateTime finishedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminMarketingRunsPage {
        private List<AdminMarketingRunItem> items;
        private long totalItems;
        private int totalPages;
        private int page;
        private int size;

        private long totalRuns;
        private long runningCount;
        private long doneCount;
        private long failedCount;
        private long cancelledCount;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminPexelsTestResponse {
        private boolean configured;
        private boolean ok;
        private int videosFound;
        private String message;
    }
}
