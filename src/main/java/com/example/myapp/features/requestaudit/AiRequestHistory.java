package com.example.myapp.features.requestaudit;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "ai_request_history", indexes = {
        @Index(name = "idx_req_history_created", columnList = "created_at"),
        @Index(name = "idx_req_history_service", columnList = "service_type")
})
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AiRequestHistory {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "job_uuid", nullable = false, unique = true, length = 64) private String jobUuid;
    @Column(name = "user_email", length = 255) private String userEmail;
    @Column(name = "model_id", length = 120) private String modelId;
    @Column(name = "service_type", length = 20) private String serviceType;
    @Column(name = "upstream_name", length = 255) private String upstreamName;
    @Column(name = "upstream_endpoint_id") private Long upstreamEndpointId;
    @Column(name = "status", length = 30) private String status;
    @Column(name = "duration_ms") private Long durationMs;
    @Column(name = "cost_credits", precision = 12, scale = 2) private BigDecimal costCredits;
    @Column(name = "output_url", length = 500) private String outputUrl;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
    @Column(name = "completed_at", nullable = false) private LocalDateTime completedAt;
}
