package com.example.myapp.features.library.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class BatchProjectAssignRequest {
    @NotEmpty(message = "Danh sách ID tài sản không được để trống")
    private List<Long> assetIds;
    private Long projectId;
}
