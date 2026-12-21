package com.example.myapp.features.sales.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SalesAnalyzeProductRequest {
    @NotBlank(message = "Vui lòng nhập link hoặc tên sản phẩm")
    private String urlOrText;
}
