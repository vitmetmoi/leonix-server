package com.example.myapp.features.admin.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminBulkUpdateProvidersRequest {

    @NotEmpty(message = "Cần chọn ít nhất 1 nhà cung cấp")
    private List<String> providerIds;

    private String avatarUrl;

    @Builder.Default
    private Boolean clearAvatarUrl = false;

    private Boolean isActive;
}
