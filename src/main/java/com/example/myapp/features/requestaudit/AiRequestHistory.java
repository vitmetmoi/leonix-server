package com.example.myapp.features.requestaudit;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "ai_request_history", indexes = {
        @Index(name = "idx_req_history_created", columnList = "created_at"),
        @Index(name = "idx_req_history_completed", columnList = "completed_at"),
        @Index(name = "idx_req_history_service", columnList = "service_type")
})
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
@ToString(exclude = {"requestParams", "requestBody", "upstreamResponse"})
public class AiRequestHistory {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "job_uuid", nullable = false, unique = true, length = 64) private String jobUuid;
    @Column(name = "user_email", length = 255) private String userEmail;
    @Column(name = "model_id", length = 120) private String modelId;
    @Column(name = "service_type", length = 20) private String serviceType;
    @Column(name = "input_mode", length = 40) private String inputMode;
    @Column(name = "http_method", length = 16) private String httpMethod;
    @Column(name = "request_endpoint", length = 500) private String requestEndpoint;
    @Column(name = "upstream_name", length = 255) private String upstreamName;
    @Column(name = "upstream_endpoint_id") private Long upstreamEndpointId;
    @Column(name = "upstream_endpoint", length = 500) private String upstreamEndpoint;
    @Column(name = "worker_task_id", length = 120) private String workerTaskId;
    @Column(name = "status", length = 30) private String status;
    @Column(name = "duration_ms") private Long durationMs;
    @Column(name = "cost_credits", precision = 12, scale = 2) private BigDecimal costCredits;
    @Column(name = "output_url", length = 500) private String outputUrl;
    @Column(name = "request_params", columnDefinition = "TEXT") private String requestParams;
    @Column(name = "request_body", columnDefinition = "TEXT") private String requestBody;
    @Column(name = "api_key_masked", length = 120) private String apiKeyMasked;
    @Column(name = "upstream_response", columnDefinition = "TEXT") private String upstreamResponse;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
    @Column(name = "completed_at", nullable = false) private LocalDateTime completedAt;
}
