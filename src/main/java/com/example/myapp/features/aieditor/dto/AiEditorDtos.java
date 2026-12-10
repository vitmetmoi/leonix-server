package com.example.myapp.features.aieditor.dto;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class AiEditorDtos {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AiEditorMediaInput {
        private String url;
        private String mediaType; // VIDEO | IMAGE
        private String name;
        private double durationSeconds;
        private Integer width;
        private Integer height;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AiEditorEdlScene {
        private int sceneOrder;
        private int mediaIndex;
        private double startSec;
        private double endSec;
        private String overlayText;
        private String voiceoverText;
        private String reason;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AiEditorConfigDto {
        private BigDecimal planCost;
        private boolean ffmpegAvailable;
        private boolean sttConfigured;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AiEditorProjectDto {
        private String editorUuid;
        private Long projectId;
        private String title;
        private String prompt;
        private String aspectRatio;
        private String targetDuration;
        private String style;
        private boolean enableVoiceover;
        private boolean enableSubtitles;
        private boolean enableBgm;
        private boolean keepOriginalAudio;
        private List<AiEditorMediaInput> sourceMedia;
        private List<AiEditorEdlScene> edl;
        private String outputVideoUrl;
        private String srtContent;
        private String status;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PlanAiEditorRequest {
        private String editorUuid;
        private Long projectId;
        private String title;
        private String prompt;
        private String aspectRatio;
        private String targetDuration;
        private String style;
        private boolean enableVoiceover;
        private boolean enableSubtitles;
        private boolean enableBgm;
        private boolean keepOriginalAudio;
        private List<AiEditorMediaInput> sourceMedia;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PlanAiEditorResponse {
        private String editorUuid;
        private List<AiEditorMediaInput> probedMedia;
        private List<AiEditorEdlScene> edl;
        private BigDecimal chargedCredits;
        private BigDecimal availableBalance;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class RenderAiEditorRequest {
        private String editorUuid;
        private String title;
        private String aspectRatio;
        private boolean enableVoiceover;
        private boolean enableSubtitles;
        private boolean enableBgm;
        private boolean keepOriginalAudio;
        private List<AiEditorMediaInput> sourceMedia;
        private List<AiEditorEdlScene> edl;
        private String provider;
        private String modelId;
        private String voiceId;
        private String languageCode;
        private Double speed;
        private Integer pitch;
        private String emotion;
        private String musicUrl;
        private String trackId;
        private Double bgmVolume;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class RenderAiEditorResponse {
        private String editorUuid;
        private String jobUuid;
        private String videoUrl;
        private String srtContent;
        private double durationSeconds;
        private BigDecimal totalCostCredits;
        private BigDecimal availableBalance;
    }
}
