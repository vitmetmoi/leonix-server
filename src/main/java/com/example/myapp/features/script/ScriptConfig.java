package com.example.myapp.features.script;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "script_configs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = {"apiKeyEncrypted", "baseSystemPrompt", "stylePromptsJson"})
@EqualsAndHashCode(of = "id")
public class ScriptConfig {

    public static final String DEFAULT_KEY = "DEFAULT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Builder.Default
    @Column(name = "config_key", nullable = false, unique = true, length = 64)
    private String configKey = DEFAULT_KEY;

    @Builder.Default
    @Column(name = "model_id", nullable = false, length = 150)
    private String modelId = "gemini-2.5-flash";

    @Builder.Default
    @Column(nullable = false, length = 60)
    private String provider = "OPENAI_COMPATIBLE"; // OPENAI_COMPATIBLE, GEMINI, GATEWAY_MODEL

    @Builder.Default
    @Column(name = "endpoint_url", nullable = false, length = 500)
    private String endpointUrl = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions";

    @Column(name = "api_key_encrypted", length = 500)
    private String apiKeyEncrypted;

    @Builder.Default
    @Column(name = "cost_credits", nullable = false, precision = 12, scale = 2)
    private BigDecimal costCredits = new BigDecimal("2000.00");

    @Builder.Default
    @Column(nullable = false)
    private Double temperature = 0.75;

    @Builder.Default
    @Column(name = "max_tokens", nullable = false)
    private Integer maxTokens = 4096;

    @Builder.Default
    @Column(name = "timeout_ms", nullable = false)
    private Integer timeoutMs = 60000;

    @Column(name = "base_system_prompt", columnDefinition = "TEXT")
    private String baseSystemPrompt;

    @Column(name = "style_prompts_json", columnDefinition = "TEXT")
    private String stylePromptsJson;

    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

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
