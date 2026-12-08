package com.example.myapp.features.voice.dto;

import lombok.*;

import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VoiceDialogueResponse {
    private String mergedAudioUrl;
    private double totalDurationSeconds;
    private BigDecimal totalCostCredits;
    private BigDecimal availableBalance;
    private boolean timedFallback;
    private List<TurnResult> turns;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class TurnResult {
        private int index;
        private String speakerName;
        private String audioUrl;
        private double durationSeconds;
        private BigDecimal costCredits;
        private boolean timedFallback;
        private String note;
    }
}
