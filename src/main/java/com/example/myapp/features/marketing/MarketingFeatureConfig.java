package com.example.myapp.features.marketing;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "marketing_feature_configs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class MarketingFeatureConfig {

    public static final String DEFAULT_KEY = "DEFAULT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Builder.Default
    @Column(name = "config_key", nullable = false, unique = true, length = 64)
    private String configKey = DEFAULT_KEY;

    @Builder.Default
    @Column(name = "banner_brief_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal bannerBriefCost = new BigDecimal("500.00");

    @Builder.Default
    @Column(name = "thread_caption_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal threadCaptionCost = new BigDecimal("233.00");

    @Builder.Default
    @Column(name = "phongcach_scene_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal phongcachSceneCost = new BigDecimal("50.00");

    @Builder.Default
    @Column(name = "voice_emotion_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal voiceEmotionCost = new BigDecimal("99.00");

    @Builder.Default
    @Column(name = "banner_recommended_model_id", length = 150)
    private String bannerRecommendedModelId = "openai-compatible-image";

    @Column(name = "pexels_api_key_encrypted", length = 500)
    private String pexelsApiKeyEncrypted;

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
