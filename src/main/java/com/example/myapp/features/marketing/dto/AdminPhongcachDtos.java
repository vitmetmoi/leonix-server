package com.example.myapp.features.marketing.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class AdminPhongcachDtos {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminPhongcachConfigResponse {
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
        private BigDecimal costCredits;
        private BigDecimal scriptCost;
        private Double temperature;
        private Integer maxTokens;
        private Integer timeoutMs;
        private String systemPromptExtra;
        private Boolean isActive;
        private LocalDateTime updatedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminPhongcachConfigRequest {
        @NotBlank(message = "Vui lòng chọn AI Model từ danh sách Models")
        private String modelId;

        @DecimalMin(value = "0.0", message = "Chi phí không được âm")
        private BigDecimal costCredits;

        @DecimalMin(value = "0.0", message = "Chi phí kịch bản không được âm")
        private BigDecimal scriptCost;

        private Double temperature;
        private Integer maxTokens;
        private Integer timeoutMs;
        private String systemPromptExtra;
        private Boolean isActive;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminPhongcachTestRequest {
        private String templateId;
        private String templateName;
        private String content;
        private Integer duration;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminPhongcachTestResponse {
        private String modelId;
        private String provider;
        private String upstreamName;
        private Long durationMs;
        private Integer charCount;
        private Boolean valid;
        private List<String> violations;
        private String htmlPreview;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminPhongcachRunItem {
        private String runUuid;
        private String userEmail;
        private String kind;
        private String status;
        private String stage;
        private BigDecimal costCredits;
        private Boolean refunded;
        private String errorMessage;
        private Integer htmlLength;
        private String streamText;
        private String inputSummary;
        private String resultTitle;
        private LocalDateTime createdAt;
        private LocalDateTime finishedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AdminPhongcachRunsPage {
        private List<AdminPhongcachRunItem> items;
        private Long totalItems;
        private Integer totalPages;
        private Integer page;
        private Integer size;
        private Long totalRuns;
        private Long runningCount;
        private Long doneCount;
        private Long failedCount;
        private Long cancelledCount;
    }
}
