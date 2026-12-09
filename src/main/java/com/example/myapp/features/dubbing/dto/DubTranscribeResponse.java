package com.example.myapp.features.dubbing.dto;

import lombok.*;

import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DubTranscribeResponse {
    private String source; // "whisper" | "srt"
    private String detectedLanguage;
    private double durationSeconds;
    private int width;
    private int height;
    private boolean hasAudio;
    private BigDecimal costCredits;
    private BigDecimal availableBalance;
    private String srtContent;
    private List<DubSegmentDto> segments;
}
