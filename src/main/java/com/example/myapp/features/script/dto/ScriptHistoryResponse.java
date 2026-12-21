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
public class ScriptHistoryResponse {
    private Long id;
    private String requestUuid;
    private String userEmail;
    private String story;
    private String narrationStyle;
    private String narrationStyleLabel;
    private String customStylePrompt;
    private String language;
    private String modelId;
    private String provider;
    private String resolvedSystemPrompt;
    private String title;
    private String script;
    private Integer wordCount;
    private List<ScriptSourceDto> sources;
    private BigDecimal costCredits;
    private Boolean refunded;
    private String status;
    private String errorMessage;
    private Long durationMs;
    private BigDecimal availableBalance;
    private LocalDateTime createdAt;
    private LocalDateTime finishedAt;
}
