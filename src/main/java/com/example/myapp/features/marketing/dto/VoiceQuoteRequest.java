package com.example.myapp.features.marketing.dto;

import lombok.*;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VoiceQuoteRequest {
    private String provider;
    private String modelId;
    private Boolean exportSrt;
    private List<String> segments;
}
