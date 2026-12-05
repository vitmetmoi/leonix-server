package com.example.myapp.features.script.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminScriptConfigResponse {
    private Long id;
    private String configKey;
    private String modelId;
    private String modelName;
    private String provider;
    private String serviceType;
    private Long dispatchGroupId;
    private String dispatchGroupCode;
    private String dispatchGroupName;
    private Integer activeUpstreamsCount;
    private Boolean modelExists;
    private Boolean modelActive;
    private Boolean modelMaintenance;
    private BigDecimal costCredits;
    private Double temperature;
    private Integer maxTokens;
    private Integer timeoutMs;
    private String baseSystemPrompt;
    private List<ScriptStyleDto> stylePrompts;
    private Boolean isActive;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
