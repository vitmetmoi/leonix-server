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
public class MusicCatalogPageResponse {
    private List<MusicTrackDto> tracks;
    private Long total;
    private Integer page;
    private Integer size;
    private Boolean hasMore;
    private MusicCategoriesSplitResponse categories;
}
