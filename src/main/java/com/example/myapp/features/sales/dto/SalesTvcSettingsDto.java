package com.example.myapp.features.sales.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SalesTvcSettingsDto {
    // 1. Nhân vật & thế giới
    @Builder.Default
    private Boolean keepCharacterConsistent = true;
    private String characterDesc;
    private String worldDesc;
    private String productAnchor;

    @Builder.Default
    private String logoMode = "placeholder"; // placeholder | preserve
    private String logoUrl;

    @Builder.Default
    private String logoPosition = "bottom-right"; // top-left | top-right | bottom-left | bottom-right | center

    @Builder.Default
    private Integer logoWidthPct = 16;

    private String heroImageUrl;
    private String heroJobUuid;
    private String refPackFrontUrl;
    private String refPackThreeQuarterUrl;
    private String refPackSideUrl;
    private String voiceBrief;
    private String musicBrief;
    private String voiceId; // nu-mien-bac | nu-mien-nam | nam-mien-bac | nam-mien-nam

    // 2. Giọng & nhạc (TTS Studio)
    @Builder.Default
    private Boolean ttsEnabled = false;
    @Builder.Default
    private String ttsProvider = "leonix-free";
    private String ttsModelId;
    private String ttsVoiceId;
    @Builder.Default
    private String ttsLanguageCode = "vi";
    @Builder.Default
    private Double ttsSpeed = 1.0;
    @Builder.Default
    private Double ttsPitch = 0.0;
    @Builder.Default
    private String ttsEmotion = "None";
    private String ttsScript;
    private String ttsAudioUrl;
    private String ttsSrtContent;

    // 3. Brand & xuất
    private String ctaText;
    private String exportAspectRatio;
    private String superText;
    @Builder.Default
    private Boolean allowTextOnVideo = false;
    @Builder.Default
    private Boolean sequentialFrameChain = true;
    @Builder.Default
    private Boolean burnSubtitles = false;
    private String imageModelId;
}
