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
public class AdminBulkDeleteDispatchGroupsResponse {
    private int clustersDeleted;
    private int nodesDeleted;
    private int capabilitiesUnbound;
    @Builder.Default
    private List<Long> notFoundIds = new ArrayList<>();
}
