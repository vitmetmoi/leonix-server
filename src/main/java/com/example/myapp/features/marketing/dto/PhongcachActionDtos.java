package com.example.myapp.features.marketing.dto;

import jakarta.validation.constraints.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

public class PhongcachActionDtos {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class StyleTemplateDto {
        private String id;
        private String name;
        private String nameEn;
        private String blurb;
        private String blurbEn;
        private String category;
        private String genre;
        private String genreEn;
        private List<String> techniques;
        private String thumbnail;
        private String systemPrompt;
        private Boolean isBuiltin;
        private Boolean isActive;
        private Integer displayOrder;
        private LocalDateTime updatedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class SaveStyleTemplateRequest {
        @NotBlank(message = "Vui lòng nhập mã phong cách (VD: 145 hoặc neon-cyber)")
        @Size(max = 32, message = "Mã phong cách tối đa 32 ký tự")
        private String styleCode;

        @NotBlank(message = "Vui lòng nhập tên phong cách")
        @Size(max = 200)
        private String name;

        private String nameEn;
        private String blurb;
        private String blurbEn;

        @NotBlank(message = "Vui lòng chọn thể loại (faceless, ads, viet-nam, multi-style)")
        private String category;

        private String genre;
        private String genreEn;
        private List<String> techniques;
        private String thumbnailUrl;
        private String systemPrompt;
        private Boolean isActive;
        private Integer displayOrder;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ScriptPlanRequest {
        @NotBlank(message = "Vui lòng chọn phong cách")
        private String templateId;

        private String templateName;
        private String templateBlurb;
        private String templateGenre;
        private List<String> templateTechniques;

        @NotBlank(message = "Vui lòng nhập ý tưởng hoặc nội dung cần lập kịch bản")
        @Size(min = 4, max = 3000)
        private String topic;

        @Builder.Default
        @Min(5)
        @Max(120)
        private Integer targetDuration = 30;

        private Integer segmentCountHint;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ScriptPlanSegmentDto {
        private String segmentId;
        private Integer index;
        private Integer startSec;
        private Integer endSec;
        private String timeRange;
        private String visualPrompt;
        private String voiceoverText;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ScriptPlanResponse {
        private String title;
        private String templateId;
        private Integer totalDuration;
        private List<ScriptPlanSegmentDto> segments;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class SegmentEditItem {
        @NotBlank(message = "Thiếu segmentId")
        private String segmentId;

        @NotBlank(message = "Mô tả hình ảnh không được trống")
        private String visualPrompt;

        private String voiceoverText;
        private String voiceAudioUrl;
        private Double voiceDurationSec;
        private String srtContent;
        private String instruction;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class EditStyleSceneSegmentsRequest {
        @NotEmpty(message = "Vui lòng chọn ít nhất 1 khoảng Thời lượng để chỉnh sửa")
        private List<SegmentEditItem> edits;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class UpdateStyleSceneSubtitleRequest {
        private Boolean subtitleEnabled;
        private StyleSceneDto.PhongcachSubtitleConfigDto subtitleConfig;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PhongcachQueueStateDto {
        private List<WorkspaceRunDto> activeRuns;
        private List<StyleSceneDto> scenes;
        private Integer runningCount;
    }
}
