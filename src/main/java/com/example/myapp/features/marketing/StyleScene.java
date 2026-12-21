package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.User;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "style_scenes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class StyleScene {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "scene_uuid", nullable = false, unique = true, length = 64)
    private String sceneUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "template_id", nullable = false, length = 16)
    private String templateId;

    @Column(name = "template_name", length = 200)
    private String templateName;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(name = "content_text", nullable = false, columnDefinition = "TEXT")
    private String contentText;

    @Builder.Default
    @Column(name = "duration_seconds", nullable = false)
    private Integer durationSeconds = 8;

    @Builder.Default
    @Column(name = "music_enabled", nullable = false)
    private Boolean musicEnabled = true;

    @Builder.Default
    @Column(name = "sfx_enabled", nullable = false)
    private Boolean sfxEnabled = true;

    @Column(name = "music_track_id", length = 64)
    private String musicTrackId;

    @Builder.Default
    @Column(name = "voice_enabled", nullable = false)
    private Boolean voiceEnabled = false;

    @Column(name = "voice_config_json", columnDefinition = "TEXT")
    private String voiceConfigJson;

    @Column(name = "voice_audio_url", length = 500)
    private String voiceAudioUrl;

    @Builder.Default
    @Column(name = "subtitle_enabled", nullable = false)
    private Boolean subtitleEnabled = true;

    @Column(name = "subtitle_config_json", columnDefinition = "TEXT")
    private String subtitleConfigJson;

    @Column(name = "html_code", nullable = false, columnDefinition = "TEXT")
    private String htmlCode;

    @Builder.Default
    @Column(name = "repairs_left", nullable = false)
    private Integer repairsLeft = 2;

    @Column(name = "script_segments_json", columnDefinition = "TEXT")
    private String scriptSegmentsJson;

    @Column(name = "script_topic", columnDefinition = "TEXT")
    private String scriptTopic;

    @Builder.Default
    @Column(name = "edit_count", nullable = false)
    private Integer editCount = 0;

    @Column(name = "exported_clip_url", length = 500)
    private String exportedClipUrl;

    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "READY";

    @Builder.Default
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Builder.Default
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @PrePersist
    @PreUpdate
    public void touchUpdatedAt() {
        this.updatedAt = LocalDateTime.now();
    }
}
