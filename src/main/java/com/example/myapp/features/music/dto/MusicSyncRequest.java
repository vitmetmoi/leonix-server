package com.example.myapp.features.music.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MusicSyncRequest {
    @Builder.Default
    private String apiBaseUrl = "https://api.freetouse.com/v3";

    @Builder.Default
    private Boolean includePremium = false;

    @Builder.Default
    private Boolean syncCategoryRelations = true;

    @Builder.Default
    private Integer limit = 0; // 0 = all tracks from API
}
