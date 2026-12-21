package com.example.myapp.features.music.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MusicCategoriesSplitResponse {
    private List<MusicCategoryDto> moods;
    private List<MusicCategoryDto> genres;
    private List<MusicCategoryDto> useCases;
    private Integer totalTracks;
}
