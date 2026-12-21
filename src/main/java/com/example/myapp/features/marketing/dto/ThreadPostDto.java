package com.example.myapp.features.marketing.dto;

import lombok.*;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ThreadPostDto {
    private String url;
    private String source; // threads | manual
    private OriginalPostDto post;
    private List<ReplyDto> replies;
    private List<String> importWarnings;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class OriginalPostDto {
        private String username;
        private String text;
        private boolean enabled;
        private List<String> images;
        private Integer likes;
        private Integer repliesCount;
        private Integer reposts;
        private Integer quotes;
        private Integer shares;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ReplyDto {
        private String id;
        private String username;
        private String text;
        private boolean enabled;
        private boolean isAuthorContinuation;
        private List<String> images;
        private Integer likes;
        private Integer repliesCount;
        private Integer reposts;
        private Integer quotes;
        private Integer shares;
    }
}
