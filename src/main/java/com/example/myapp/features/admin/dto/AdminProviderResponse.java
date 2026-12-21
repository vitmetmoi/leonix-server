package com.example.myapp.features.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminProviderResponse {
    private String id;
    private String name;
    private String subtitle;
    private String description;
    private String logoUrl;
    private String avatarUrl;
    private String toneHex;
    private String serviceTypes;
    private Boolean isFree;
    private Boolean isActive;
    private Integer displayOrder;

    private Double speedMin;
    private Double speedMax;
    private Double speedDefault;
    private Double speedStep;
    private String speedParamName;

    private Boolean supportsPitch;
    private Integer pitchMin;
    private Integer pitchMax;
    private Integer pitchDefault;
    private Integer pitchStep;
    private String pitchParamName;

    private Boolean supportsEmotions;
    private List<String> emotions;
    private List<AdminProviderRequest.LanguageItem> languages;
    private String voiceSyncUrl;
    private Boolean voiceSyncApiKeyConfigured;

    private Long modelsCount;
    private Long voicesCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
