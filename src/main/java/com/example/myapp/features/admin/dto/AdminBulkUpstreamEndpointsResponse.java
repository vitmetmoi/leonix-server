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
public class AdminBulkUpstreamEndpointsResponse {
    private int nodesCreated;
    private int nodesUpdated;
    private int nodesDeleted;
    private int notFoundCount;
    @Builder.Default
    private List<Long> notFoundIds = new ArrayList<>();
}
