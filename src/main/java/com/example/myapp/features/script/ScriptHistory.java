package com.example.myapp.features.script;

import com.example.myapp.features.auth.User;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "script_history", indexes = {
        @Index(name = "idx_script_history_user_created", columnList = "user_id, created_at"),
        @Index(name = "idx_script_history_status", columnList = "status"),
        @Index(name = "idx_script_history_created", columnList = "created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = {"user", "story", "resolvedSystemPrompt", "generatedScript"})
@EqualsAndHashCode(of = "id")
public class ScriptHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "request_uuid", nullable = false, unique = true, length = 64)
    private String requestUuid;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "user_email", nullable = false, length = 150)
    private String userEmail;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String story;

    @Column(name = "narration_style", nullable = false, length = 64)
    private String narrationStyle;

    @Column(name = "narration_style_label", length = 200)
    private String narrationStyleLabel;

    @Column(name = "custom_style_prompt", columnDefinition = "TEXT")
    private String customStylePrompt;

    @Builder.Default
    @Column(nullable = false, length = 10)
    private String language = "vi";

    @Column(name = "model_id", length = 150)
    private String modelId;

    @Column(length = 60)
    private String provider;

    @Column(name = "resolved_system_prompt", columnDefinition = "TEXT")
    private String resolvedSystemPrompt;

    @Column(name = "generated_title", length = 300)
    private String generatedTitle;

    @Column(name = "generated_script", columnDefinition = "TEXT")
    private String generatedScript;

    @Builder.Default
    @Column(name = "word_count", nullable = false)
    private Integer wordCount = 0;

    @Column(name = "sources_json", columnDefinition = "TEXT")
    private String sourcesJson;

    @Builder.Default
    @Column(name = "cost_credits", nullable = false, precision = 12, scale = 2)
    private BigDecimal costCredits = BigDecimal.ZERO;

    @Builder.Default
    @Column(nullable = false)
    private Boolean refunded = false;

    @Builder.Default
    @Column(nullable = false, length = 20)
    private String status = "PROCESSING"; // PROCESSING, COMPLETED, FAILED

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Builder.Default
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;
}
