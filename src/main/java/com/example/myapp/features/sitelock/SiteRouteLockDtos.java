package com.example.myapp.features.sitelock;

import lombok.*;

import java.time.LocalDateTime;

public final class SiteRouteLockDtos {
    private SiteRouteLockDtos() {}

    @Data @NoArgsConstructor @AllArgsConstructor @Builder
    public static class Response {
        private String routeKey;
        private boolean locked;
        private String reasonCode;
        private LocalDateTime updatedAt;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class UpdateRequest {
        private String routeKey;
        private Boolean locked;
        private String reasonCode;
    }
}
