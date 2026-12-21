package com.example.myapp.features.script.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PublicScriptConfigResponse {
    private String modelId;
    private BigDecimal costCredits;
    private Boolean isActive;
    private List<ScriptStyleDto> styles;
}
