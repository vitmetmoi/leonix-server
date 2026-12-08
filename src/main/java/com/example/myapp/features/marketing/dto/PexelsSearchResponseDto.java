package com.example.myapp.features.marketing.dto;

import lombok.*;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PexelsSearchResponseDto {
    private String query;
    private int page;
    private boolean apiKeyConfigured;
    private boolean hasMore;
    private String note;
    private List<PexelsVideoItemDto> videos;
}
