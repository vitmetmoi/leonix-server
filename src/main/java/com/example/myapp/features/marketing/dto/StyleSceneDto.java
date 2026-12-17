package com.example.myapp.features.marketing.dto;

import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StyleSceneDto {
    private String sceneUuid;
    private String templateId;
    private String templateName;
    private String title;
    private String contentText;
    private String scriptTopic;
    private Integer durationSeconds;
    private Boolean musicEnabled;
    private Boolean sfxEnabled;
    private String musicTrackId;
    private Boolean voiceEnabled;
    private PhongcachVoiceConfigDto voiceConfig;
    private String voiceAudioUrl;
    private Boolean subtitleEnabled;
    private PhongcachSubtitleConfigDto subtitleConfig;
    private String htmlCode;
    private List<StyleSceneSegmentDto> segments;
    private Integer editCount;
    private Integer repairsLeft;
    private String exportedClipUrl;
    private String status;
    private LocalDateTime createdAt;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PhongcachVoiceConfigDto {
        private Boolean enabled;
        private String provider;
        private String modelId;
        private String voiceId;
        private String voiceName;
        private String voiceTag;
        private String languageCode;
        private Double speed;
        private Double pitch;
        private String emotion;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PhongcachSubtitleConfigDto {
        private Boolean enabled;
        private String mode;
        private String position;
        private Integer fontSize;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class StyleSceneSegmentDto {
        private String segmentId;
        private Integer index;
        private Integer startSec;
        private Integer endSec;
        private String timeRange;
        private String visualPrompt;
        private String voiceoverText;
        private String voiceAudioUrl;
        private Double voiceDurationSec;
        private String srtContent;
        private String htmlCode;
        private LocalDateTime updatedAt;
    }
}
