package com.example.myapp.features.requestaudit.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RequestHistoryResponse {
    private Long id;
    private String jobUuid;
    private String userEmail;
    private String modelId;
    private String serviceType;
    private String inputMode;
    private String httpMethod;
    private String requestEndpoint;
    private String upstreamName;
    private Long upstreamEndpointId;
    private String upstreamEndpoint;
    private String workerTaskId;
    private String status;
    private Long durationMs;
    private BigDecimal costCredits;
    private String outputUrl;
    private String requestParams;
    private String requestBody;
    private String apiKeyMasked;
    private String upstreamResponse;
    private LocalDateTime createdAt;
    private LocalDateTime completedAt;
}
