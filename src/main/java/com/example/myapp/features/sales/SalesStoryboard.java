package com.example.myapp.features.sales;

import com.example.myapp.features.auth.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "sales_storyboards")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SalesStoryboard {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "storyboard_uuid", nullable = false, unique = true, length = 64)
    private String storyboardUuid;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "project_id")
    private Long projectId;

    @Column(name = "project_name", length = 150)
    private String projectName;

    @Column(name = "product_name", length = 300)
    private String productName;

    @Column(name = "product_url", length = 1000)
    private String productUrl;

    @Column(name = "product_images_json", columnDefinition = "TEXT")
    private String productImagesJson;

    @Column(name = "context_images_json", columnDefinition = "TEXT")
    private String contextImagesJson;

    @Column(name = "selling_price", length = 64)
    private String sellingPrice;

    @Column(name = "original_price", length = 64)
    private String originalPrice;

    @Column(name = "usp_text", columnDefinition = "TEXT")
    private String uspText;

    @Column(name = "script_style", nullable = false, length = 64)
    private String scriptStyle;

    @Column(name = "template_id", nullable = false, length = 64)
    private String templateId;

    @Column(name = "template_title", length = 180)
    private String templateTitle;

    @Builder.Default
    @Column(name = "scene_count", nullable = false)
    private Integer sceneCount = 1;

    @Column(name = "voice_id", length = 64)
    private String voiceId;

    @Column(name = "music_track_json", columnDefinition = "TEXT")
    private String musicTrackJson;

    @Builder.Default
    @Column(name = "bgm_volume", nullable = false)
    private Double bgmVolume = 0.20;

    @Column(name = "final_video_url", length = 500)
    private String finalVideoUrl;

    @Column(name = "final_video_error", columnDefinition = "TEXT")
    private String finalVideoError;

    @Column(name = "video_model_id", nullable = false, length = 150)
    private String videoModelId;

    @Column(name = "video_model_name", length = 180)
    private String videoModelName;

    @Column(length = 20)
    private String duration;

    @Column(length = 20)
    private String resolution;

    @Column(name = "aspect_ratio", length = 20)
    private String aspectRatio;

    @Column(name = "hook_headline", length = 300)
    private String hookHeadline;

    @Builder.Default
    @Column(name = "generated_by", nullable = false, length = 30)
    private String generatedBy = "TEMPLATE";

    @Column(name = "ai_note", columnDefinition = "TEXT")
    private String aiNote;

    @Column(name = "scenes_json", nullable = false, columnDefinition = "TEXT")
    private String scenesJson;

    @Builder.Default
    @Column(name = "estimated_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal estimatedCost = BigDecimal.ZERO;

    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "DRAFT";

    @Builder.Default
    @Column(name = "current_step", nullable = false, length = 32)
    private String currentStep = "concept";

    @Column(name = "selected_concept_id", length = 64)
    private String selectedConceptId;

    @Column(name = "concepts_json", columnDefinition = "TEXT")
    private String conceptsJson;

    @Column(name = "tvc_settings_json", columnDefinition = "TEXT")
    private String tvcSettingsJson;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
