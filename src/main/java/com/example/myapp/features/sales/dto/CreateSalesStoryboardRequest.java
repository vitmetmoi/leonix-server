package com.example.myapp.features.sales.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateSalesStoryboardRequest {
    private Long projectId;
    private String productName;
    private String productUrl;
    private List<String> productImages;
    private List<String> contextImages;
    private String sellingPrice;
    private String originalPrice;
    private String uspText;
    private String ctaText;

    @Builder.Default
    private String scriptStyle = "ugc-review";

    @Builder.Default
    private String templateId = "hook-sp-benefit-cta";

    @Builder.Default
    @Min(1)
    @Max(4)
    private Integer sceneCount = 1;

    @Builder.Default
    private String voiceId = "nu-mien-bac";

    private Map<String, Object> musicTrack;

    @Builder.Default
    private Double bgmVolume = 0.20;

    @NotBlank(message = "Vui lòng chọn model tạo video")
    private String modelId;

    private String duration;
    private String resolution;
    private String aspectRatio;
    private Boolean renderImmediately;
}
