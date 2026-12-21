package com.example.myapp.features.marketing.dto;

import jakarta.validation.constraints.*;
import lombok.*;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateStyleSceneRequest {
    @NotBlank(message = "Vui lòng chọn phong cách")
    private String templateId;

    private String templateName;
    private String templateBlurb;
    private String templateGenre;
    private List<String> templateTechniques;

    @NotBlank(message = "Nhập nội dung cho video (ít nhất vài câu).")
    @Size(min = 4, max = 4000, message = "Nội dung video cần từ 4 đến 4000 ký tự")
    private String content;

    @Builder.Default
    @Min(3)
    @Max(120)
    private Integer duration = 8;

    @Builder.Default
    private Boolean music = true;

    @Builder.Default
    private Boolean sfx = true;

    private String musicTrackId;

    @Builder.Default
    private Boolean voiceEnabled = false;

    private StyleSceneDto.PhongcachVoiceConfigDto voiceConfig;

    private String voiceAudioUrl;

    @Builder.Default
    private Boolean subtitleEnabled = true;

    private StyleSceneDto.PhongcachSubtitleConfigDto subtitleConfig;

    private List<SceneSegmentInput> segments;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class SceneSegmentInput {
        private String segmentId;
        private Integer startSec;
        private Integer endSec;
        private String timeRange;
        private String visualPrompt;
        private String voiceoverText;
        private String voiceAudioUrl;
        private Double voiceDurationSec;
        private String srtContent;
    }
}
