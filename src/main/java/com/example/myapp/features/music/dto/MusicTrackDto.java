package com.example.myapp.features.music.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MusicTrackDto {
    private String id;
    private String source;
    private String title;
    private String artist;
    private String cover;
    private String coverMd;
    private String url;
    private Double duration;
    private String genre;
    private String mood;
    private String primaryUseCase;
    private List<String> moods;
    private List<String> genres;
    private List<String> useCases;
    private List<String> tags;
    private List<Integer> waveform;
    private Boolean isPremium;
    private Boolean isActive;
    private Integer staffOrder;
    private Long views;
    private Long plays;
    private Long likes;
    private Long downloads;
    private LocalDateTime releaseDate;
    private String attributionText;
    private Boolean saved;
}
