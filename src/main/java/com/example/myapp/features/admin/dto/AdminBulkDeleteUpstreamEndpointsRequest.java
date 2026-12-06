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
public class AdminBulkDeleteUpstreamEndpointsRequest {

    @Builder.Default
    private List<Long> endpointIds = new ArrayList<>();

    @Builder.Default
    private List<Long> dispatchGroupIds = new ArrayList<>();
}
