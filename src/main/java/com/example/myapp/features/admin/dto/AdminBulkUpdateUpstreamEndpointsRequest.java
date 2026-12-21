package com.example.myapp.features.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminBulkUpdateUpstreamEndpointsRequest {

    @Builder.Default
    private List<Long> endpointIds = new ArrayList<>();

    @Builder.Default
    private List<Long> dispatchGroupIds = new ArrayList<>();

    private String name;
    private Integer priority;
    private Integer weight;
    private String endpointUrl;
    private String pollingUrlTemplate;
    private Boolean clearPollingUrl;
    private String mediaUploadUrl;
    private Boolean clearMediaUploadUrl;
    private String httpMethod;
    private String headersTemplate;
    private String apiKey;
    private Boolean clearApiKey;
    private String requestBodyTemplate;
    private String responseMapping;
    private String pollResponseMapping;
    private Boolean isActive;
    private Boolean resetHealth;
}
