package com.example.myapp.features.flow.dto;

import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

public class FlowDtos {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class FlowShotDto {
        private Long id;
        private int shotOrder;
        private String title;
        private String modelId;
        private String mode;
        private String duration;
        private String aspectRatio;
        private String resolution;
        private String prompt;
        private List<String> referenceImages;
        private String jobUuid;
        private String outputUrl;
        private String status;
        private String errorMessage;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class FlowStoryboardDto {
        private Long id;
        private String flowUuid;
        private Long projectId;
        private String title;
        private String finalVideoUrl;
        private List<FlowShotDto> shots;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateFlowRequest {
        private Long projectId;
        private String title;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SaveFlowRequest {
        private Long projectId;
        private String title;
        private List<FlowShotDto> shots;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MergeFlowRequest {
        private List<Long> orderedShotIds;
        private String musicUrl;
        private String trackId;
        private Double bgmVolume;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class MergeFlowResponse {
        private Long flowId;
        private String videoUrl;
        private int clipCount;
        private String jobUuid;
    }
}
