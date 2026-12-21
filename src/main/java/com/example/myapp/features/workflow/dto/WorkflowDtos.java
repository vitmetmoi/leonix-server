package com.example.myapp.features.workflow.dto;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class WorkflowDtos {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class WorkflowNodeDto {
        private String id;
        private String type; // TEXT, IMAGE, VIDEO
        private double x;
        private double y;
        private String title;
        private String text;
        private String prompt;
        private String imageUrl;
        private String modelId;
        private String duration;
        private String resolution;
        private String aspectRatio;
        private String narrationText;
        private String overlayText;
        private String jobUuid;
        private String outputUrl;
        private String status;
        private String errorMessage;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class WorkflowEdgeDto {
        private String id;
        private String source;
        private String target;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class WorkflowDto {
        private String workflowUuid;
        private Long projectId;
        private String title;
        private List<WorkflowNodeDto> nodes;
        private List<WorkflowEdgeDto> edges;
        private String viewportJson;
        private String finalVideoUrl;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SaveWorkflowRequest {
        private String workflowUuid;
        private Long projectId;
        private String title;
        private List<WorkflowNodeDto> nodes;
        private List<WorkflowEdgeDto> edges;
        private String viewportJson;
        private String finalVideoUrl;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class WorkflowConfigDto {
        private BigDecimal aiCostPerScene;
        private BigDecimal editCost;
        private boolean ffmpegAvailable;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AiGenerateWorkflowRequest {
        private String inputType; // idea | script
        private String prompt;
        private Integer sceneCount; // null or <=0 means auto (up to 8)
        private String duration; // 4s, 5s, 6s, 8s, 10s
        private String aspectRatio; // 16:9, 9:16, 1:1
        private String linkMode; // auto, chain, independent
        private Long projectId;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AiGenerateWorkflowResponse {
        private String title;
        private List<WorkflowNodeDto> nodes;
        private List<WorkflowEdgeDto> edges;
        private int sceneCount;
        private BigDecimal chargedCredits;
        private BigDecimal refundedCredits;
        private BigDecimal availableBalance;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AiEditWorkflowRequest {
        private String instruction;
        private String selectedNodeId;
        private String title;
        private List<WorkflowNodeDto> nodes;
        private List<WorkflowEdgeDto> edges;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AiEditWorkflowResponse {
        private String title;
        private List<WorkflowNodeDto> nodes;
        private List<WorkflowEdgeDto> edges;
        private BigDecimal chargedCredits;
        private BigDecimal availableBalance;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AssembleClipItem {
        private String nodeId;
        private String videoUrl;
        private String narrationText;
        private String overlayText;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AssembleWorkflowRequest {
        private String workflowUuid;
        private String title;
        private List<AssembleClipItem> clips;
        private String musicUrl;
        private String trackId;
        private Double bgmVolume;
        private String provider;
        private String modelId;
        private String voiceId;
        private String languageCode;
        private Double speed;
        private Integer pitch;
        private String emotion;
        private Boolean burnCaptions;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AssembleWorkflowResponse {
        private String jobUuid;
        private String videoUrl;
        private int clipCount;
        private BigDecimal totalCostCredits;
        private BigDecimal availableBalance;
    }
}
