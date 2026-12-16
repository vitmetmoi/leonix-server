package com.example.myapp.features.sales.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class QaSalesSceneRequest {
    @NotNull(message = "sceneNumber không được để trống")
    private Integer sceneNumber;

    @NotBlank(message = "decision không được để trống")
    private String decision; // APPROVED | REJECTED

    private Boolean autoRerender;
}
