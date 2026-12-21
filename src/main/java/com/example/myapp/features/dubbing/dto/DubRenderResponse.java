package com.example.myapp.features.dubbing.dto;

import lombok.*;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DubRenderResponse {
    private String jobUuid;
    private String videoUrl;
    private String srtContent;
    private double durationSeconds;
    private BigDecimal totalCostCredits;
    private BigDecimal availableBalance;
    private int segmentCount;
}
