package com.example.myapp.features.sampleprompt.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SamplePromptRequest {
    @NotBlank(message = "Tiêu đề sample prompt không được để trống")
    private String title;

    @NotBlank(message = "Danh mục không được để trống")
    private String category;

    @NotBlank(message = "Loại media không được để trống")
    private String serviceType;

    @NotBlank(message = "Prompt không được để trống")
    private String prompt;

    private String modelName;
    private String aspectRatio;
    private String mediaUrl;
    private String mediaType;
    private String sourceUrl;
    private String sourcePageUrl;
    private String workbenchUrl;
    private String sourceAuthor;
    private String sourceLicense;

    @NotBlank(message = "Slug không được để trống")
    private String slug;

    private Boolean isPublished;
    private Integer displayOrder;
}
