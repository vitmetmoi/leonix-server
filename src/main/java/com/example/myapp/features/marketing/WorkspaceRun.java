package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.User;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "workspace_runs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class WorkspaceRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_uuid", nullable = false, unique = true, length = 64)
    private String runUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, length = 40)
    private String kind;

    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "QUEUED"; // QUEUED, RUNNING, DONE, FAILED

    @Builder.Default
    @Column(nullable = false, length = 40)
    private String stage = "writing"; // writing, checking, fixing, saving, done, failed

    @Column(name = "input_json", columnDefinition = "TEXT")
    private String inputJson;

    @Column(name = "stream_text", columnDefinition = "TEXT")
    private String streamText;

    @Column(name = "result_json", columnDefinition = "TEXT")
    private String resultJson;

    @Builder.Default
    @Column(name = "cost_credits", nullable = false, precision = 12, scale = 2)
    private BigDecimal costCredits = BigDecimal.ZERO;

    @Builder.Default
    @Column(nullable = false)
    private Boolean refunded = false;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Builder.Default
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Builder.Default
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @PrePersist
    @PreUpdate
    public void touchUpdatedAt() {
        this.updatedAt = LocalDateTime.now();
    }
}
