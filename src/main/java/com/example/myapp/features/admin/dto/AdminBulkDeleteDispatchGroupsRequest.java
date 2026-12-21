package com.example.myapp.features.admin.dto;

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
public class AdminBulkDeleteDispatchGroupsRequest {

    @NotEmpty(message = "Danh sách dispatchGroupIds không được để trống")
    @Builder.Default
    private List<Long> dispatchGroupIds = new ArrayList<>();
}
