package com.example.myapp.features.requestaudit;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "ai_request_errors", indexes = {
        @Index(name = "idx_req_errors_created", columnList = "failed_at"),
        @Index(name = "idx_req_errors_stage", columnList = "stage")
})
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AiRequestError {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "job_uuid", length = 64) private String jobUuid;
    @Column(name = "user_email", length = 255) private String userEmail;
    @Column(name = "model_id", length = 120) private String modelId;
    @Column(name = "service_type", length = 20) private String serviceType;
    @Column(name = "upstream_name", length = 255) private String upstreamName;
    @Column(name = "request_params", columnDefinition = "TEXT") private String requestParams;
    @Column(name = "request_body", columnDefinition = "TEXT") private String requestBody;
    @Column(name = "api_key_masked", length = 120) private String apiKeyMasked;
    @Column(name = "upstream_response", columnDefinition = "TEXT") private String upstreamResponse;
    @Column(name = "upstream_endpoint", length = 500) private String upstreamEndpoint;
    @Column(name = "stage", nullable = false, length = 40) private String stage;
    @Column(name = "error_message", columnDefinition = "TEXT") private String errorMessage;
    @Column(name = "failed_at", nullable = false) private LocalDateTime failedAt;
}
