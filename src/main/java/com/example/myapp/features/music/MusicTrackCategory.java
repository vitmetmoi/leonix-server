package com.example.myapp.features.music;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(
        name = "music_track_categories",
        uniqueConstraints = @UniqueConstraint(columnNames = {"track_id", "category_id"})
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MusicTrackCategory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "track_id", nullable = false, length = 64)
    private String trackId;

    @Column(name = "category_id", nullable = false, length = 64)
    private String categoryId;
}
