package com.example.myapp.features.marketing.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.util.List;

public class ThreadActionRequests {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ImportRequest {
        @NotBlank(message = "Vui lòng dán link bài viết Threads")
        private String url;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TextsRequest {
        private List<String> texts;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RenderShortVideoRequest {
        private String backgroundVideoUrl;
        private List<String> audioUrls;
        private String musicUrl;
        private String trackId;
        private Double voiceVolume;
        private Double bgmVolume;
        private String srtContent;
        private Double durationSeconds;
        private String outputStem;
    }
}
