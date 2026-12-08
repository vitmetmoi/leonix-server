package com.example.myapp.features.gateway;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Locale;

@Entity
@Table(name = "ai_providers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
public class AiProvider {

    @Id
    @Column(nullable = false, length = 64)
    private String id; // e.g., elevenlabs, minimax, leonix-free, xai, google

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 200)
    private String subtitle;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "logo_url", length = 500)
    private String logoUrl;

    @Column(name = "avatar_url", length = 500)
    private String avatarUrl;

    @Builder.Default
    @Column(name = "tone_hex", length = 20)
    private String toneHex = "#8ec8ff";

    @Builder.Default
    @Column(name = "service_types", nullable = false, length = 100)
    private String serviceTypes = "IMAGE,VIDEO";

    @Builder.Default
    @Column(name = "is_free", nullable = false)
    private Boolean isFree = false;

    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Builder.Default
    @Column(name = "display_order", nullable = false)
    private Integer displayOrder = 0;

    // Voice & Upstream Parameter Configuration
    @Builder.Default
    @Column(name = "speed_min", nullable = false)
    private Double speedMin = 0.5;

    @Builder.Default
    @Column(name = "speed_max", nullable = false)
    private Double speedMax = 2.0;

    @Builder.Default
    @Column(name = "speed_default", nullable = false)
    private Double speedDefault = 1.0;

    @Builder.Default
    @Column(name = "speed_step", nullable = false)
    private Double speedStep = 0.05;

    @Builder.Default
    @Column(name = "speed_param_name", nullable = false, length = 64)
    private String speedParamName = "speed";

    @Builder.Default
    @Column(name = "supports_pitch", nullable = false)
    private Boolean supportsPitch = false;

    @Builder.Default
    @Column(name = "pitch_min", nullable = false)
    private Integer pitchMin = -12;

    @Builder.Default
    @Column(name = "pitch_max", nullable = false)
    private Integer pitchMax = 12;

    @Builder.Default
    @Column(name = "pitch_default", nullable = false)
    private Integer pitchDefault = 0;

    @Builder.Default
    @Column(name = "pitch_step", nullable = false)
    private Integer pitchStep = 1;

    @Builder.Default
    @Column(name = "pitch_param_name", nullable = false, length = 64)
    private String pitchParamName = "pitch";

    @Builder.Default
    @Column(name = "supports_emotions", nullable = false)
    private Boolean supportsEmotions = false;

    @Column(name = "emotions_json", columnDefinition = "TEXT")
    private String emotionsJson;

    @Column(name = "languages_json", columnDefinition = "TEXT")
    private String languagesJson;

    @Column(name = "voice_sync_url", length = 500)
    private String voiceSyncUrl;

    @JsonIgnore
    @Column(name = "voice_sync_api_key_encrypted", length = 500)
    private String voiceSyncApiKeyEncrypted;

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
    public boolean supportsServiceType(String targetType) {
        if (targetType == null || targetType.isBlank()) {
            return true;
        }
        String needle = targetType.trim().toUpperCase(Locale.ROOT);
        if (serviceTypes == null || serviceTypes.isBlank()) {
            return false;
        }
        return Arrays.stream(serviceTypes.split("[,\\s]+"))
                .map(s -> s.trim().toUpperCase(Locale.ROOT))
                .anyMatch(s -> "ALL".equals(s) || needle.equals(s));
    }

    @Transient
    public String getEffectiveAvatarUrl() {
        if (avatarUrl != null && !avatarUrl.isBlank()) {
            return avatarUrl;
        }
        return logoUrl;
    }
}
