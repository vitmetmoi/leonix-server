package com.example.myapp.features.sales.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UpdateSalesScenesRequest {
    @NotEmpty(message = "Danh sách cảnh không được để trống")
    private List<SalesSceneDto> scenes;
}
