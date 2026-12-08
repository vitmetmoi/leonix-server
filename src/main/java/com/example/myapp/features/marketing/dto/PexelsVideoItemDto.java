package com.example.myapp.features.marketing.dto;

import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PexelsVideoItemDto {
    private String id;
    private int duration;
    private int width;
    private int height;
    private String author;
    private String pexelsUrl;
    private String thumbnailUrl;
    private String videoUrl;
    private String proxyVideoUrl;
}
