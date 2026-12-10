package com.example.myapp.features.aieditor;

import com.example.myapp.features.auth.User;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "ai_editor_projects")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = {"user"})
@EqualsAndHashCode(of = "id")
public class AiEditorProject {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "editor_uuid", nullable = false, unique = true, length = 64)
    private String editorUuid;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "project_id")
    private Long projectId;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String prompt;

    @Builder.Default
    @Column(name = "aspect_ratio", nullable = false, length = 16)
    private String aspectRatio = "9:16";

    @Builder.Default
    @Column(name = "target_duration", nullable = false, length = 16)
    private String targetDuration = "auto";

    @Builder.Default
    @Column(nullable = false, length = 64)
    private String style = "auto";

    @Builder.Default
    @Column(name = "enable_voiceover", nullable = false)
    private Boolean enableVoiceover = false;

    @Builder.Default
    @Column(name = "enable_subtitles", nullable = false)
    private Boolean enableSubtitles = true;

    @Builder.Default
    @Column(name = "enable_bgm", nullable = false)
    private Boolean enableBgm = true;

    @Builder.Default
    @Column(name = "keep_original_audio", nullable = false)
    private Boolean keepOriginalAudio = true;

    @Column(name = "source_media_json", nullable = false, columnDefinition = "TEXT")
    private String sourceMediaJson;

    @Column(name = "edl_json", columnDefinition = "TEXT")
    private String edlJson;

    @Column(name = "output_video_url", length = 500)
    private String outputVideoUrl;

    @Column(name = "srt_content", columnDefinition = "TEXT")
    private String srtContent;

    @Builder.Default
    @Column(nullable = false, length = 32)
    private String status = "DRAFT";

    @Builder.Default
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Builder.Default
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
