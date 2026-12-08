package com.example.myapp.features.admin.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminProviderRequest {

    @NotBlank(message = "Provider ID không được để trống")
    private String id;

    @NotBlank(message = "Tên nhà cung cấp không được để trống")
    private String name;

    private String subtitle;
    private String description;
    private String logoUrl;
    private String avatarUrl;
    private String toneHex;
    private String serviceTypes; // comma-separated e.g. VOICE,IMAGE,VIDEO
    private Boolean isFree;
    private Boolean isActive;
    private Integer displayOrder;

    // Voice & Upstream Parameter Settings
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
    private List<LanguageItem> languages;
    private String voiceSyncUrl;
    private String voiceSyncApiKey;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class LanguageItem {
        private String code;
        private String label;
    }
}
