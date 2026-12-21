package com.example.myapp.features.music;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "music_tracks")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MusicTrack {

    @Id
    @Column(length = 64)
    private String id;

    @Builder.Default
    @Column(nullable = false, length = 40)
    private String source = "FREETOUSE";

    @Column(nullable = false, length = 255)
    private String title;

    @Column(nullable = false, length = 255)
    private String artist;

    @Column(name = "cover_url", length = 500)
    private String coverUrl;

    @Column(name = "cover_md_url", length = 500)
    private String coverMdUrl;

    @Column(name = "audio_url", nullable = false, length = 500)
    private String audioUrl;

    @Builder.Default
    @Column(nullable = false)
    private Double duration = 0.0;

    @Column(length = 120)
    private String genre;

    @Column(length = 120)
    private String mood;

    @Column(name = "primary_use_case", length = 120)
    private String primaryUseCase;

    @Column(name = "moods_json", columnDefinition = "TEXT")
    private String moodsJson;

    @Column(name = "genres_json", columnDefinition = "TEXT")
    private String genresJson;

    @Column(name = "use_cases_json", columnDefinition = "TEXT")
    private String useCasesJson;

    @Column(name = "tags_json", columnDefinition = "TEXT")
    private String tagsJson;

    @Column(name = "waveform_json", columnDefinition = "TEXT")
    private String waveformJson;

    @Builder.Default
    @Column(name = "is_premium", nullable = false)
    private Boolean isPremium = false;

    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Builder.Default
    @Column(name = "staff_order", nullable = false)
    private Integer staffOrder = 0;

    @Builder.Default
    @Column(nullable = false)
    private Long views = 0L;

    @Builder.Default
    @Column(nullable = false)
    private Long plays = 0L;

    @Builder.Default
    @Column(nullable = false)
    private Long likes = 0L;

    @Builder.Default
    @Column(nullable = false)
    private Long downloads = 0L;

    @Column(name = "release_date")
    private LocalDateTime releaseDate;

    @Column(name = "attribution_text", length = 500)
    private String attributionText;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
