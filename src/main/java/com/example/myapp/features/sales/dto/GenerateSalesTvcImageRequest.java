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
public class GenerateSalesTvcImageRequest {
    @NotBlank(message = "kind không được để trống")
    private String kind; // hero | ref-pack

    @NotBlank(message = "imageModelId không được để trống")
    private String imageModelId;

    private String resolution;
    private String aspectRatio;
}
