package com.example.myapp.features.music.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SaveMusicTrackRequest {
    private String id;

    @NotBlank(message = "Tên bài nhạc không được để trống")
    private String title;

    @NotBlank(message = "Tên nghệ sĩ không được để trống")
    private String artist;

    private String cover;

    @NotBlank(message = "URL file MP3/Audio không được để trống")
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
    private String attributionText;
}
