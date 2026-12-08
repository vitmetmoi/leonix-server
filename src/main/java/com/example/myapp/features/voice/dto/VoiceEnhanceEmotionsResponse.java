package com.example.myapp.features.voice.dto;

import lombok.*;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VoiceEnhanceEmotionsResponse {
    private String enhancedText;
    private BigDecimal costCredits;
    private BigDecimal availableBalance;
}
