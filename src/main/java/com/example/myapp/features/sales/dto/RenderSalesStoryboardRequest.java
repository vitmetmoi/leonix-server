package com.example.myapp.features.sales.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RenderSalesStoryboardRequest {
    private List<Integer> sceneNumbers;
    private String modelId;
    private String duration;
    private String resolution;
    private String aspectRatio;
    private Boolean includeVoiceover;
}
