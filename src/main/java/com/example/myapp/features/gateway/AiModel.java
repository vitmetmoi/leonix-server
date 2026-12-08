package com.example.myapp.features.gateway;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Entity
@Table(name = "ai_models")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = {"capabilitiesList", "pricingList", "aiProvider"})
@EqualsAndHashCode(of = "id")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
public class AiModel {

    @Id
    @Column(nullable = false, length = 100)
    private String id; // e.g. xai/grok-imagine-video, eleven_v3

    @Column(nullable = false, length = 100)
    private String name;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "provider_id", nullable = false)
    private AiProvider aiProvider;

    @Column(name = "service_type", nullable = false, length = 20)
    private String serviceType; // VIDEO, IMAGE, VOICE, SCRIPT

    @Column(columnDefinition = "TEXT")
    private String capabilities; // JSON metadata for client ui capabilities

    @Column(name = "avatar_url", length = 500)
    private String avatarUrl;

    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Builder.Default
    @Column(name = "is_maintenance", nullable = false)
    private Boolean isMaintenance = false;

    @Builder.Default
    @Column(name = "display_order", nullable = false)
    private Integer displayOrder = 0;

    @JsonIgnore
    @Builder.Default
    @OneToMany(mappedBy = "model", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<AiCapability> capabilitiesList = new ArrayList<>();

    @JsonIgnore
    @Builder.Default
    @OneToMany(mappedBy = "model", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<AiModelPricing> pricingList = new ArrayList<>();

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
    public String getProvider() {
        return aiProvider != null ? aiProvider.getId() : null;
    }

    @Transient
    public String getProviderName() {
        return aiProvider != null ? aiProvider.getName() : null;
    }

    public void setProvider(String providerId) {
        if (providerId == null || providerId.isBlank()) {
            return;
        }
        String clean = providerId.trim().toLowerCase(Locale.ROOT);
        if (this.aiProvider == null || !clean.equalsIgnoreCase(this.aiProvider.getId())) {
            this.aiProvider = AiProvider.builder()
                    .id(clean)
                    .name(providerId.trim())
                    .build();
        }
    }

    public static class AiModelBuilder {
        public AiModelBuilder provider(String providerId) {
            if (providerId != null && !providerId.isBlank()) {
                String clean = providerId.trim().toLowerCase(Locale.ROOT);
                this.aiProvider = AiProvider.builder()
                        .id(clean)
                        .name(providerId.trim())
                        .build();
            }
            return this;
        }
    }
}
