package com.example.myapp.features.admin.dto;

import com.example.myapp.features.gateway.AiDispatchGroup;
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
public class AdminBulkCreateDispatchGroupsResponse {
    private int clustersCreated;
    private int clustersSkipped;
    private int nodesCreated;
    @Builder.Default
    private List<String> createdGroupCodes = new ArrayList<>();
    @Builder.Default
    private List<String> skippedGroupCodes = new ArrayList<>();
    @Builder.Default
    private List<AiDispatchGroup> groups = new ArrayList<>();
}
