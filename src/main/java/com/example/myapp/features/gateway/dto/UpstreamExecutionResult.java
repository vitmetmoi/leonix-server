package com.example.myapp.features.gateway.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UpstreamExecutionResult {
    private boolean success;
    private String upstreamName;
    private String endpointUrl;
    private String httpMethod;
    private String apiKeyMasked;
    private int priorityUsed;
    private String workerTaskId;
    private String outputUrl;
    private String transcriptSrt;
    private String rawResponse;
    private String renderedRequestBody;
    private String errorMessage;
    private int attemptsCount;
    private Long upstreamEndpointId;
    private String pollingUrlTemplate;
    private String responseMapping;
    private String status;
    private Integer progress;
    private Integer queueAhead;
    private boolean asynchronous;
}
