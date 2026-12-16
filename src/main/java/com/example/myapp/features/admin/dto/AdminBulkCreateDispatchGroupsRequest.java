package com.example.myapp.features.admin.dto;

import jakarta.validation.Valid;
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
public class AdminBulkCreateDispatchGroupsRequest {

    @NotEmpty(message = "Danh sách cụm cần tạo không được để trống")
    @Valid
    @Builder.Default
    private List<ClusterItem> clusters = new ArrayList<>();

    @Builder.Default
    private String strategy = "PRIORITY_FAILOVER";

    @Builder.Default
    private String failoverStatusCodes = "429,500,502,503,504";

    @Builder.Default
    private Integer maxRetriesPerUpstream = 1;

    @Builder.Default
    private Integer timeoutMs = 30000;

    @Builder.Default
    private Boolean skipExisting = true;

    private InitialNodeTemplate initialNode;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ClusterItem {
        private String groupCode;
        private String name;
        private String strategy;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class InitialNodeTemplate {
        private String name;
        @Builder.Default
        private Integer priority = 1;
        @Builder.Default
        private Integer weight = 100;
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
}
