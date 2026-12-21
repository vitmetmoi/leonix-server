package com.example.myapp.features.script.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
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
public class AdminScriptConfigRequest {

    @NotBlank(message = "Vui lòng chọn AI Model từ danh sách Models")
    private String modelId;

    @DecimalMin(value = "0.0", message = "Chi phí không được âm")
    private BigDecimal costCredits;

    private Double temperature;

    private Integer maxTokens;

    private Integer timeoutMs;

    private String baseSystemPrompt;

    private List<ScriptStyleDto> stylePrompts;

    private Boolean isActive;
}
