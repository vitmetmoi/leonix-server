package com.example.myapp.features.marketing.dto;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WorkspaceRunDto {
    private String runUuid;
    private String kind;
    private String status;
    private String stage;
    private String streamText;
    private Object result;
    private BigDecimal costCredits;
    private Boolean refunded;
    private String errorMessage;
    private BigDecimal availableBalance;
    private LocalDateTime createdAt;
    private LocalDateTime finishedAt;
}
