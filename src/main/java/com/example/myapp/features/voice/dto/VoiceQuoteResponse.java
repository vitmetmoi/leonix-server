package com.example.myapp.features.voice.dto;

import lombok.*;

import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VoiceQuoteResponse {
    private String provider;
    private String modelId;
    private int totalCharacters;
    private BigDecimal totalCredits;
    private boolean includesCaptionsSurcharge;
    private boolean inputWasSrt;
    private BigDecimal availableBalance;
    private List<BigDecimal> segmentCredits;
}
