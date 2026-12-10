package com.example.myapp.features.tools.dto;

import lombok.*;

import java.util.List;

public class FreeMediaToolsDtos {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class StitchRequest {
        private List<String> clipUrls;
        private String aspectRatio; // 16:9 | 9:16 | 1:1
        private boolean muteOriginal;
        private boolean saveToLibrary;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class StitchResponse {
        private String videoUrl;
        private int clipCount;
        private String jobUuid;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SocialResolveRequest {
        private String url;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class SocialFormatOption {
        private String formatId;
        private String qualityLabel;
        private String ext;
        private Long fileSizeBytes;
        private String url;
        private boolean hasAudio;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class SocialResolveResponse {
        private String platform;
        private String originalUrl;
        private String title;
        private String uploader;
        private String thumbnailUrl;
        private Double durationSeconds;
        private String downloadUrl;
        private String proxyDownloadUrl;
        private String extractor;
        private List<SocialFormatOption> formats;
    }
}
