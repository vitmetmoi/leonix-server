package com.example.myapp.features.dubbing.dto;

import lombok.*;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DubRenderRequest {
    private String mediaUrl;
    private String title;

    @Builder.Default
    private String mode = "DUB"; // DUB | VOICEOVER | SUBTITLE_ONLY

    private String targetLanguage;
    private List<DubSegmentDto> segments;

    // Voiceover single-script text (used in VOICEOVER mode)
    private String voiceoverText;

    // TTS selection
    private String provider;
    private String modelId;
    private String voiceId;
    private Double speed;
    private Double pitch;
    private String emotion;

    // Mixing & output options
    @Builder.Default
    private Boolean muteOriginalAudio = true;

    @Builder.Default
    private Boolean removeVocals = false;

    @Builder.Default
    private Double originalVolume = 0.25;

    @Builder.Default
    private Double voiceVolume = 1.0;

    private String musicUrl;
    private String trackId;

    @Builder.Default
    private Double bgmVolume = 0.20;

    // Subtitle & framing options
    @Builder.Default
    private Boolean exportSrt = false;

    @Builder.Default
    private Boolean burnSubtitles = true;

    @Builder.Default
    private String aspectRatio = "original"; // original | 9:16 | 16:9 | 1:1

    @Builder.Default
    private String resolution = "original"; // original | 720p | 1080p

    @Builder.Default
    private Boolean karaokeHighlight = false;

    @Builder.Default
    private String fontName = "Arial";

    @Builder.Default
    private Integer fontSizePct = 100;

    @Builder.Default
    private String textColorHex = "#ffffff";

    @Builder.Default
    private String highlightColorHex = "#ffe14a";

    @Builder.Default
    private String outlineColorHex = "#000000";

    @Builder.Default
    private Integer outlineThickness = 47;

    @Builder.Default
    private Boolean roundedBox = false;

    @Builder.Default
    private Boolean uppercase = false;

    @Builder.Default
    private Integer positionPct = 84;
}
