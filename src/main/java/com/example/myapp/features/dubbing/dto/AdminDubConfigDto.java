package com.example.myapp.features.dubbing.dto;

import lombok.*;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminDubConfigDto {
    private String sttEndpointUrl;
    private String sttApiKey;
    private Boolean clearSttApiKey;
    private boolean sttApiKeyConfigured;
    private String sttApiKeyMasked;
    private String sttModel;
    private BigDecimal sttCostPerMinute;
    private boolean sttConfigured;
    private boolean ffmpegAvailable;
}
