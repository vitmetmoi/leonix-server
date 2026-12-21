package com.example.myapp.features.flow;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "flow_shots")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = {"storyboard"})
@EqualsAndHashCode(of = "id")
public class FlowShot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "storyboard_id", nullable = false)
    private FlowStoryboard storyboard;

    @Builder.Default
    @Column(name = "shot_order", nullable = false)
    private Integer shotOrder = 0;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(name = "model_id", length = 150)
    private String modelId;

    @Builder.Default
    @Column(nullable = false, length = 32)
    private String mode = "t2v";

    @Builder.Default
    @Column(nullable = false, length = 16)
    private String duration = "5s";

    @Builder.Default
    @Column(name = "aspect_ratio", nullable = false, length = 16)
    private String aspectRatio = "16:9";

    @Builder.Default
    @Column(nullable = false, length = 16)
    private String resolution = "720p";

    @Column(columnDefinition = "TEXT")
    private String prompt;

    @Column(name = "reference_images_json", columnDefinition = "TEXT")
    private String referenceImagesJson;

    @Column(name = "job_uuid", length = 64)
    private String jobUuid;

    @Column(name = "output_url", length = 500)
    private String outputUrl;

    @Builder.Default
    @Column(nullable = false, length = 32)
    private String status = "DRAFT";

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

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
