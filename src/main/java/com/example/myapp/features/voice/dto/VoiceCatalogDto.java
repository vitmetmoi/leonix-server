package com.example.myapp.features.voice.dto;

import lombok.*;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VoiceCatalogDto {
    private boolean ready;
    private List<ProviderDto> providers;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ProviderDto {
        private String id;
        private String name;
        private String subtitle;
        private String description;
        private String logoUrl;
        private String avatarUrl;
        private boolean free;
        private String toneHex;

        private double speedMin;
        private double speedMax;
        private double speedDefault;
        private double speedStep;
        private String speedParamName;

        private boolean supportsPitch;
        private int pitchMin;
        private int pitchMax;
        private int pitchDefault;
        private int pitchStep;
        private String pitchParamName;

        private boolean supportsEmotions;
        private List<String> emotions;
        private List<ModelDto> models;
        private List<VoicePresetDto> voices;
        private List<LanguageDto> languages;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ModelDto {
        private String id;
        private String name;
        private String description;
        private String avatarUrl;
        private String previewUrl;
        private double creditsPerChar;
        private boolean supportsEmotions;
        private boolean supportsSrt;
        private List<String> supportedLanguages;
        private List<String> unsupportedLanguages;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class VoicePresetDto {
        private String id;
        private String name;
        private String language;
        private String gender;
        private String age;
        private String category;
        private String tag;
        private String description;
        private String previewUrl;
        private String previewImageUrl;
        private Double defaultSpeed;
        private Integer defaultPitch;
        private boolean isDefault;
        private String source;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class VoiceListResponse {
        private String provider;
        private String source; // database | upstream | builtin
        private List<VoicePresetDto> voices;
        private boolean hasMore;
        private int total;
        private int page;
        private int pageSize;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class LanguageDto {
        private String code;
        private String label;
    }
}
