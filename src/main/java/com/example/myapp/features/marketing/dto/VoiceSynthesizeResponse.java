package com.example.myapp.features.marketing.dto;

import lombok.*;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VoiceSynthesizeResponse {
    private String jobUuid;
    private String audioUrl;
    private String srtContent;
    private double durationSeconds;
    private BigDecimal costCredits;
    private BigDecimal availableBalance;
    private boolean timedFallback;
    private String note;
}
