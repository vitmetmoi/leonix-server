package com.example.myapp.features.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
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
public class AdminBulkCreateUpstreamEndpointsRequest {

    @NotEmpty(message = "Vui lòng chọn ít nhất 1 cụm điều phối")
    @Builder.Default
    private List<Long> dispatchGroupIds = new ArrayList<>();

    private String name;

    @Builder.Default
    private Integer priority = 1;

    @Builder.Default
    private Integer weight = 100;

    @NotBlank(message = "Endpoint URL không được để trống")
    private String endpointUrl;

    private String pollingUrlTemplate;

    private String mediaUploadUrl;

    @Builder.Default
    private String httpMethod = "POST";

    @Builder.Default
    private String headersTemplate = "{}";

    private String apiKey;

    @Builder.Default
    private String requestBodyTemplate = "{}";

    @Builder.Default
    private String responseMapping = "{}";

    @Builder.Default
    private String pollResponseMapping = "{}";

    @Builder.Default
    private Boolean isActive = true;
}
