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
public class SalesConceptDto {
    private String id;
    private String title;
    private String subtitle;
    private String arc;
    private String lightingFamily;
    private String environmentSuffix;
    private Integer beatCount;
    private String conceptPromptPreview;
    private List<SalesSceneDto> scenes;
}
