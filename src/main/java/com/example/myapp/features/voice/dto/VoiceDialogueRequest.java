package com.example.myapp.features.voice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.*;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VoiceDialogueRequest {
    private String name;

    @Builder.Default
    private Double pauseSeconds = 0.35;

    @Builder.Default
    private Boolean mergeAudio = true;

    @Builder.Default
    private Boolean exportSrt = false;

    @NotEmpty(message = "Cần ít nhất 1 lượt hội thoại")
    @Valid
    private List<DialogueTurn> turns;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class DialogueTurn {
        private String speakerName;
        private String provider;
        private String modelId;
        private String voiceId;
        private String languageCode;
        private Double speed;
        private Double pitch;
        private String emotion;

        @NotBlank(message = "Lời thoại không được để trống")
        private String text;
    }
}
