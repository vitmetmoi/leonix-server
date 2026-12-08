package com.example.myapp.features.marketing.dto;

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
        private boolean free;
        private String toneHex;
        private double speedMin;
        private double speedMax;
        private boolean supportsPitch;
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
        private double creditsPerChar;
        private boolean supportsEmotions;
        private boolean supportsSrt;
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
        private String previewUrl;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class VoiceListResponse {
        private String provider;
        private String source; // upstream | builtin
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
