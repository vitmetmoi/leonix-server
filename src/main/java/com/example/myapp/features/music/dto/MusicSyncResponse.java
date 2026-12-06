package com.example.myapp.features.music.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MusicSyncResponse {
    private String source;
    private Integer categoriesSynced;
    private Integer tracksCreated;
    private Integer tracksUpdated;
    private Integer tracksSkipped;
    private Integer premiumSkipped;
    private Integer totalStoredTracks;
    private Long durationMs;
}
