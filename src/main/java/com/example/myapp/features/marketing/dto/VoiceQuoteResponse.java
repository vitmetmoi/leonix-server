package com.example.myapp.features.marketing.dto;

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
    private List<BigDecimal> segmentCredits;
}
