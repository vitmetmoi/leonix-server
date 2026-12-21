package com.example.myapp.features.marketing;

import com.example.myapp.features.script.ScriptConfig;
import com.example.myapp.features.script.ScriptConfigRepository;
import com.example.myapp.features.script.ScriptLlmClient;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class MarketingLlmHelper {

    private final ScriptConfigRepository scriptConfigRepository;
    private final ScriptLlmClient scriptLlmClient;
    private final MarketingConfigService marketingConfigService;

    public MarketingLlmHelper(
            ScriptConfigRepository scriptConfigRepository,
            ScriptLlmClient scriptLlmClient
    ) {
        this(scriptConfigRepository, scriptLlmClient, null);
    }

    @Autowired
    public MarketingLlmHelper(
            ScriptConfigRepository scriptConfigRepository,
            ScriptLlmClient scriptLlmClient,
            MarketingConfigService marketingConfigService
    ) {
        this.scriptConfigRepository = scriptConfigRepository;
        this.scriptLlmClient = scriptLlmClient;
        this.marketingConfigService = marketingConfigService;
    }

    public ScriptConfig getActiveScriptConfig(int minMaxTokens) {
        ScriptConfig base = scriptConfigRepository.findByConfigKey(ScriptConfig.DEFAULT_KEY)
                .orElseThrow(() -> new IllegalStateException("Chưa cấu hình AI Script / LLM trong Admin > AI Script & Config."));

        if (!Boolean.TRUE.equals(base.getIsActive())) {
            throw new IllegalStateException("Hệ thống AI Text/LLM hiện đang tạm bảo trì bởi Quản trị viên.");
        }

        int desiredTokens = Math.max(base.getMaxTokens() != null ? base.getMaxTokens() : 4096, minMaxTokens);
        return ScriptConfig.builder()
                .id(base.getId())
                .configKey(base.getConfigKey())
                .modelId(base.getModelId())
                .provider(base.getProvider())
                .endpointUrl(base.getEndpointUrl())
                .apiKeyEncrypted(base.getApiKeyEncrypted())
                .costCredits(base.getCostCredits())
                .temperature(base.getTemperature())
                .maxTokens(desiredTokens)
                .timeoutMs(Math.max(base.getTimeoutMs() != null ? base.getTimeoutMs() : 60000, 90000))
                .baseSystemPrompt(base.getBaseSystemPrompt())
                .stylePromptsJson(base.getStylePromptsJson())
                .isActive(base.getIsActive())
                .build();
    }

    public ScriptConfig getPhongcachLlmConfig(int minMaxTokens) {
        MarketingFeatureConfig mCfg = marketingConfigService != null ? marketingConfigService.getOrCreateConfig() : null;
        return resolveFeatureLlmConfig(
                "PHONGCACH",
                mCfg != null ? mCfg.getPhongcachModelId() : null,
                mCfg != null ? mCfg.getPhongcachTemperature() : null,
                mCfg != null ? mCfg.getPhongcachMaxTokens() : null,
                mCfg != null ? mCfg.getPhongcachTimeoutMs() : null,
                mCfg != null ? mCfg.getPhongcachIsActive() : Boolean.TRUE,
                "Tính năng Video Phong Cách hiện đang tạm bảo trì bởi Quản trị viên.",
                "Chưa chọn AI Model cho Video Phong Cách trong Admin > AI Phong Cách.",
                minMaxTokens,
                8192,
                120000
        );
    }

    public ScriptConfig getBannerLlmConfig(int minMaxTokens) {
        MarketingFeatureConfig mCfg = marketingConfigService != null ? marketingConfigService.getOrCreateConfig() : null;
        return resolveFeatureLlmConfig(
                "BANNER",
                mCfg != null ? mCfg.getBannerLlmModelId() : null,
                mCfg != null ? mCfg.getBannerLlmTemperature() : null,
                mCfg != null ? mCfg.getBannerLlmMaxTokens() : null,
                mCfg != null ? mCfg.getBannerLlmTimeoutMs() : null,
                mCfg != null ? mCfg.getBannerIsActive() : Boolean.TRUE,
                "Tính năng AI Banner Quảng Cáo hiện đang tạm bảo trì bởi Quản trị viên.",
                "Chưa chọn AI Model cho Banner Quảng Cáo trong Admin > Studio Features > Banner Quảng Cáo.",
                minMaxTokens,
                2048,
                90000
        );
    }

    public ScriptConfig getThreadLlmConfig(int minMaxTokens) {
        MarketingFeatureConfig mCfg = marketingConfigService != null ? marketingConfigService.getOrCreateConfig() : null;
        return resolveFeatureLlmConfig(
                "THREAD",
                mCfg != null ? mCfg.getThreadLlmModelId() : null,
                mCfg != null ? mCfg.getThreadLlmTemperature() : null,
                mCfg != null ? mCfg.getThreadLlmMaxTokens() : null,
                mCfg != null ? mCfg.getThreadLlmTimeoutMs() : null,
                mCfg != null ? mCfg.getThreadIsActive() : Boolean.TRUE,
                "Tính năng Threads Video hiện đang tạm bảo trì bởi Quản trị viên.",
                "Chưa chọn AI Model cho Threads Video trong Admin > Studio Features > Threads Video.",
                minMaxTokens,
                2048,
                90000
        );
    }

    public ScriptConfig getSalesLlmConfig(int minMaxTokens) {
        MarketingFeatureConfig mCfg = marketingConfigService != null ? marketingConfigService.getOrCreateConfig() : null;
        return resolveFeatureLlmConfig(
                "SALES",
                mCfg != null ? mCfg.getSalesLlmModelId() : null,
                mCfg != null ? mCfg.getSalesLlmTemperature() : null,
                mCfg != null ? mCfg.getSalesLlmMaxTokens() : null,
                mCfg != null ? mCfg.getSalesLlmTimeoutMs() : null,
                mCfg != null ? mCfg.getSalesIsActive() : Boolean.TRUE,
                "Tính năng Video Bán Hàng AI hiện đang tạm bảo trì bởi Quản trị viên.",
                "Chưa chọn AI Model cho Video Bán Hàng trong Admin > Studio Features > Video Bán Hàng.",
                minMaxTokens,
                4096,
                120000
        );
    }

    public ScriptConfig getFacelessLlmConfig(int minMaxTokens) {
        MarketingFeatureConfig mCfg = marketingConfigService != null ? marketingConfigService.getOrCreateConfig() : null;
        return resolveFeatureLlmConfig(
                "FACELESS",
                mCfg != null ? mCfg.getFacelessLlmModelId() : null,
                mCfg != null ? mCfg.getFacelessLlmTemperature() : null,
                mCfg != null ? mCfg.getFacelessLlmMaxTokens() : null,
                mCfg != null ? mCfg.getFacelessLlmTimeoutMs() : null,
                mCfg != null ? mCfg.getFacelessIsActive() : Boolean.TRUE,
                "Tính năng Faceless Video hiện đang tạm bảo trì bởi Quản trị viên.",
                "Chưa chọn AI Model cho Trợ lý Kịch bản Faceless trong Admin > Studio Features > Faceless Video.",
                minMaxTokens,
                2048,
                90000
        );
    }

    public ScriptConfig resolveFeatureLlmConfig(
            String configKey,
            String configuredModelId,
            Double temperature,
            Integer maxTokens,
            Integer timeoutMs,
            Boolean isActive,
            String maintenanceMsg,
            String unconfiguredMsg,
            int minMaxTokens,
            int defaultMaxTokens,
            int defaultTimeoutMs
    ) {
        if (Boolean.FALSE.equals(isActive)) {
            throw new IllegalStateException(maintenanceMsg);
        }

        String trimmedModelId = configuredModelId != null ? configuredModelId.trim() : "";
        ScriptConfig scriptBase = scriptConfigRepository.findByConfigKey(ScriptConfig.DEFAULT_KEY).orElse(null);

        String resolvedModelId = !trimmedModelId.isBlank()
                ? trimmedModelId
                : (scriptBase != null && scriptBase.getModelId() != null ? scriptBase.getModelId().trim() : "");

        if (resolvedModelId.isBlank()) {
            throw new IllegalStateException(unconfiguredMsg);
        }
        if (trimmedModelId.isBlank() && scriptBase != null && !Boolean.TRUE.equals(scriptBase.getIsActive())) {
            throw new IllegalStateException("Hệ thống AI Text/LLM hiện đang tạm bảo trì bởi Quản trị viên.");
        }

        double resolvedTemp = temperature != null
                ? temperature
                : (scriptBase != null && scriptBase.getTemperature() != null ? scriptBase.getTemperature() : 0.75);
        int resolvedBaseTokens = maxTokens != null
                ? maxTokens
                : (scriptBase != null && scriptBase.getMaxTokens() != null ? scriptBase.getMaxTokens() : defaultMaxTokens);
        int resolvedTimeout = timeoutMs != null
                ? timeoutMs
                : (scriptBase != null && scriptBase.getTimeoutMs() != null
                        ? Math.max(scriptBase.getTimeoutMs(), defaultTimeoutMs)
                        : defaultTimeoutMs);

        return ScriptConfig.builder()
                .configKey(configKey)
                .modelId(resolvedModelId)
                .temperature(resolvedTemp)
                .maxTokens(Math.max(resolvedBaseTokens, minMaxTokens))
                .timeoutMs(resolvedTimeout)
                .isActive(true)
                .build();
    }

    public ScriptLlmClient.RawCompletionResult complete(
            String systemPrompt,
            String userPrompt,
            String rawContext,
            String language,
            int minMaxTokens
    ) {
        ScriptConfig config = getActiveScriptConfig(minMaxTokens);
        return scriptLlmClient.generateRawCompletion(config, systemPrompt, userPrompt, rawContext, language, true);
    }

    public ScriptLlmClient.RawCompletionResult completeBanner(
            String systemPrompt,
            String userPrompt,
            String rawContext,
            String language,
            int minMaxTokens
    ) {
        ScriptConfig config = getBannerLlmConfig(minMaxTokens);
        return scriptLlmClient.generateRawCompletion(config, systemPrompt, userPrompt, rawContext, language, true);
    }

    public ScriptLlmClient.RawCompletionResult completeThread(
            String systemPrompt,
            String userPrompt,
            String rawContext,
            String language,
            int minMaxTokens
    ) {
        ScriptConfig config = getThreadLlmConfig(minMaxTokens);
        return scriptLlmClient.generateRawCompletion(config, systemPrompt, userPrompt, rawContext, language, true);
    }

    public ScriptLlmClient.RawCompletionResult completeFaceless(
            String systemPrompt,
            String userPrompt,
            String rawContext,
            String language,
            int minMaxTokens
    ) {
        ScriptConfig config = getFacelessLlmConfig(minMaxTokens);
        return scriptLlmClient.generateRawCompletion(config, systemPrompt, userPrompt, rawContext, language, true);
    }

    public ScriptLlmClient.RawCompletionResult completePhongcach(
            String systemPrompt,
            String userPrompt,
            String rawContext,
            String language,
            int minMaxTokens
    ) {
        ScriptConfig config = getPhongcachLlmConfig(minMaxTokens);
        return scriptLlmClient.generateRawCompletion(config, systemPrompt, userPrompt, rawContext, language, false);
    }

    public JsonNode parseJsonResult(String rawText) {
        String clean = scriptLlmClient.extractCleanJsonObject(rawText);
        if (clean == null) {
            return null;
        }
        return scriptLlmClient.readLenientJson(clean);
    }
}
