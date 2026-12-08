package com.example.myapp.features.voice;

import com.example.myapp.features.gateway.AiProvider;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "ai_voices",
        uniqueConstraints = @UniqueConstraint(name = "uq_ai_voices_provider_voice", columnNames = {"provider_id", "voice_id"})
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = "aiProvider")
@EqualsAndHashCode(of = "id")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
public class AiVoice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "provider_id", nullable = false)
    private AiProvider aiProvider;

    @Column(name = "voice_id", nullable = false, length = 150)
    private String voiceId;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(length = 50)
    private String language;

    @Column(length = 50)
    private String gender;

    @Column(length = 50)
    private String age;

    @Column(length = 100)
    private String category;

    @Column(length = 300)
    private String tag;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "preview_url", length = 600)
    private String previewUrl;

    @Column(name = "preview_image_url", length = 600)
    private String previewImageUrl;

    @Column(name = "default_speed")
    private Double defaultSpeed;

    @Column(name = "default_pitch")
    private Integer defaultPitch;

    @Builder.Default
    @Column(name = "is_default", nullable = false)
    private Boolean isDefault = false;

    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Builder.Default
    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;

    @Builder.Default
    @Column(nullable = false, length = 30)
    private String source = "MANUAL"; // MANUAL | SYNCED

    @Column(name = "extra_params_json", columnDefinition = "TEXT")
    private String extraParamsJson;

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

    @Transient
    public String getProviderId() {
        return aiProvider != null ? aiProvider.getId() : null;
    }
}
