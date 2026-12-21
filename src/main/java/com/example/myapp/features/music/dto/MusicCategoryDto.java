package com.example.myapp.features.music.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MusicCategoryDto {
    private String id;
    private String type; // MOOD, GENRE, USE_CASE
    private String name;
    private String description;
    private String thumbnailUrl;
    private Long views;
    private Integer trackCount;
}
