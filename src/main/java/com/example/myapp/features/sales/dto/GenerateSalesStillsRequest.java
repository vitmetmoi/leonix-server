package com.example.myapp.features.sales.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GenerateSalesStillsRequest {
    private List<Integer> sceneNumbers;
    @NotBlank(message = "Vui lòng chọn model tạo ảnh")
    private String imageModelId;
    private String resolution;
    private String aspectRatio;
}
