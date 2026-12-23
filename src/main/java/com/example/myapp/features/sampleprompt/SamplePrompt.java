package com.example.myapp.features.sampleprompt;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.time.LocalDateTime;

@Entity
@Table(name = "sample_prompts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString
@EqualsAndHashCode(of = "id")
public class SamplePrompt {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, length = 60)
    private String category;

    @Column(name = "service_type", nullable = false, length = 20)
    private String serviceType;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String prompt;

    @Column(name = "model_name", length = 120)
    private String modelName;

    @Column(name = "aspect_ratio", length = 30)
    private String aspectRatio;

    @Column(name = "media_url", length = 1000)
    private String mediaUrl;

    @Column(name = "media_type", nullable = false, length = 20)
    private String mediaType;

    @Column(name = "source_url", length = 1000)
    private String sourceUrl;

    @Column(name = "source_page_url", length = 500)
    private String sourcePageUrl;

    @Column(name = "workbench_url", length = 500)
    private String workbenchUrl;

    @Column(name = "source_author", length = 200)
    private String sourceAuthor;

    @Column(name = "source_license", length = 1000)
    private String sourceLicense;

    @Column(nullable = false, unique = true, length = 220)
    private String slug;

    @Builder.Default
    @Column(name = "is_published", nullable = false)
    private Boolean isPublished = true;

    @Builder.Default
    @Column(name = "display_order", nullable = false)
    private Integer displayOrder = 0;

    @Builder.Default
    @Column(name = "likes_count", nullable = false)
    private Integer likesCount = 0;

    @Builder.Default
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Builder.Default
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();
}
