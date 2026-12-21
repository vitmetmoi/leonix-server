package com.example.myapp.features.marketing;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "marketing_feature_configs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class MarketingFeatureConfig {

    public static final String DEFAULT_KEY = "DEFAULT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Builder.Default
    @Column(name = "config_key", nullable = false, unique = true, length = 64)
    private String configKey = DEFAULT_KEY;

    @Builder.Default
    @Column(name = "banner_brief_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal bannerBriefCost = new BigDecimal("500.00");

    @Builder.Default
    @Column(name = "thread_caption_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal threadCaptionCost = new BigDecimal("233.00");

    @Builder.Default
    @Column(name = "phongcach_scene_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal phongcachSceneCost = new BigDecimal("50.00");

    @Builder.Default
    @Column(name = "phongcach_script_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal phongcachScriptCost = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "voice_emotion_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal voiceEmotionCost = new BigDecimal("99.00");

    @Builder.Default
    @Column(name = "banner_recommended_model_id", length = 150)
    private String bannerRecommendedModelId = "openai-compatible-image";

    @Column(name = "pexels_api_key_encrypted", length = 500)
    private String pexelsApiKeyEncrypted;

    @Column(name = "stt_endpoint_url", length = 500)
    private String sttEndpointUrl;

    @Column(name = "stt_api_key_encrypted", length = 500)
    private String sttApiKeyEncrypted;

    @Builder.Default
    @Column(name = "stt_model", nullable = false, length = 120)
    private String sttModel = "whisper-1";

    @Builder.Default
    @Column(name = "stt_cost_per_minute", nullable = false, precision = 12, scale = 2)
    private BigDecimal sttCostPerMinute = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "workflow_ai_cost_per_scene", nullable = false, precision = 12, scale = 2)
    private BigDecimal workflowAiCostPerScene = new BigDecimal("99.00");

    @Builder.Default
    @Column(name = "workflow_edit_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal workflowEditCost = new BigDecimal("149.00");

    @Builder.Default
    @Column(name = "ai_editor_plan_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal aiEditorPlanCost = new BigDecimal("490.00");

    @Column(name = "phongcach_model_id", length = 150)
    private String phongcachModelId;

    @Builder.Default
    @Column(name = "phongcach_temperature", nullable = false)
    private Double phongcachTemperature = 0.75;

    @Builder.Default
    @Column(name = "phongcach_max_tokens", nullable = false)
    private Integer phongcachMaxTokens = 8192;

    @Builder.Default
    @Column(name = "phongcach_timeout_ms", nullable = false)
    private Integer phongcachTimeoutMs = 120000;

    @Column(name = "phongcach_system_prompt_extra", columnDefinition = "TEXT")
    private String phongcachSystemPromptExtra;

    @Builder.Default
    @Column(name = "phongcach_is_active", nullable = false)
    private Boolean phongcachIsActive = true;

    // Sales (/studio/sales)
    @Column(name = "sales_llm_model_id", length = 150)
    private String salesLlmModelId;

    @Builder.Default
    @Column(name = "sales_llm_temperature", nullable = false)
    private Double salesLlmTemperature = 0.75;

    @Builder.Default
    @Column(name = "sales_llm_max_tokens", nullable = false)
    private Integer salesLlmMaxTokens = 4096;

    @Builder.Default
    @Column(name = "sales_llm_timeout_ms", nullable = false)
    private Integer salesLlmTimeoutMs = 120000;

    @Column(name = "sales_system_prompt_extra", columnDefinition = "TEXT")
    private String salesSystemPromptExtra;

    @Column(name = "sales_default_video_model_id", length = 150)
    private String salesDefaultVideoModelId;

    @Column(name = "sales_default_image_model_id", length = 150)
    private String salesDefaultImageModelId;

    @Builder.Default
    @Column(name = "sales_voice_model_id", nullable = false, length = 150)
    private String salesVoiceModelId = "elevenlabs-multilingual-v2";

    @Builder.Default
    @Column(name = "sales_max_scenes", nullable = false)
    private Integer salesMaxScenes = 4;

    @Builder.Default
    @Column(name = "sales_is_active", nullable = false)
    private Boolean salesIsActive = true;

    // Banner (/studio/banner)
    @Column(name = "banner_llm_model_id", length = 150)
    private String bannerLlmModelId;

    @Builder.Default
    @Column(name = "banner_llm_temperature", nullable = false)
    private Double bannerLlmTemperature = 0.75;

    @Builder.Default
    @Column(name = "banner_llm_max_tokens", nullable = false)
    private Integer bannerLlmMaxTokens = 2048;

    @Builder.Default
    @Column(name = "banner_llm_timeout_ms", nullable = false)
    private Integer bannerLlmTimeoutMs = 90000;

    @Column(name = "banner_system_prompt_extra", columnDefinition = "TEXT")
    private String bannerSystemPromptExtra;

    @Builder.Default
    @Column(name = "banner_is_active", nullable = false)
    private Boolean bannerIsActive = true;

    // Threads Video (/studio/thread)
    @Column(name = "thread_llm_model_id", length = 150)
    private String threadLlmModelId;

    @Builder.Default
    @Column(name = "thread_llm_temperature", nullable = false)
    private Double threadLlmTemperature = 0.75;

    @Builder.Default
    @Column(name = "thread_llm_max_tokens", nullable = false)
    private Integer threadLlmMaxTokens = 2048;

    @Builder.Default
    @Column(name = "thread_llm_timeout_ms", nullable = false)
    private Integer threadLlmTimeoutMs = 90000;

    @Column(name = "thread_prompt_extra", columnDefinition = "TEXT")
    private String threadPromptExtra;

    @Builder.Default
    @Column(name = "thread_import_enabled", nullable = false)
    private Boolean threadImportEnabled = true;

    @Builder.Default
    @Column(name = "thread_speech_norm_llm_enabled", nullable = false)
    private Boolean threadSpeechNormLlmEnabled = true;

    @Builder.Default
    @Column(name = "thread_is_active", nullable = false)
    private Boolean threadIsActive = true;

    // Faceless Video (/studio/faceless)
    @Builder.Default
    @Column(name = "faceless_max_script_chars", nullable = false)
    private Integer facelessMaxScriptChars = 5000;

    @Builder.Default
    @Column(name = "faceless_segment_max_chars", nullable = false)
    private Integer facelessSegmentMaxChars = 220;

    @Builder.Default
    @Column(name = "faceless_server_render_enabled", nullable = false)
    private Boolean facelessServerRenderEnabled = true;

    @Builder.Default
    @Column(name = "faceless_ai_assist_enabled", nullable = false)
    private Boolean facelessAiAssistEnabled = false;

    @Column(name = "faceless_llm_model_id", length = 150)
    private String facelessLlmModelId;

    @Builder.Default
    @Column(name = "faceless_llm_temperature", nullable = false)
    private Double facelessLlmTemperature = 0.75;

    @Builder.Default
    @Column(name = "faceless_llm_max_tokens", nullable = false)
    private Integer facelessLlmMaxTokens = 2048;

    @Builder.Default
    @Column(name = "faceless_llm_timeout_ms", nullable = false)
    private Integer facelessLlmTimeoutMs = 90000;

    @Builder.Default
    @Column(name = "faceless_script_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal facelessScriptCost = new BigDecimal("100.00");

    @Column(name = "faceless_prompt_extra", columnDefinition = "TEXT")
    private String facelessPromptExtra;

    @Builder.Default
    @Column(name = "faceless_is_active", nullable = false)
    private Boolean facelessIsActive = true;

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
