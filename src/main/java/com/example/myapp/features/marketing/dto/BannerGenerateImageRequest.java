package com.example.myapp.features.marketing.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BannerGenerateImageRequest {
    private String draftId;

    @NotBlank(message = "Model tạo ảnh không được để trống")
    private String modelId;

    @Builder.Default
    private String resolution = "1k";

    @Builder.Default
    private String aspectRatio = "3:4";

    private String product;
    private String brand;
    private String notes;
    private String captionText;
    private String visualDesignPrompt;
    private List<String> referenceImages;
    private Long projectId;
}
