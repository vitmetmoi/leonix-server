package com.example.myapp.features.marketing;

import com.example.myapp.features.script.ScriptConfig;
import com.example.myapp.features.script.ScriptConfigRepository;
import com.example.myapp.features.script.ScriptLlmClient;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MarketingLlmHelper {

    private final ScriptConfigRepository scriptConfigRepository;
    private final ScriptLlmClient scriptLlmClient;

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

    public ScriptLlmClient.RawCompletionResult complete(
            String systemPrompt,
            String userPrompt,
            String rawContext,
            String language,
            int minMaxTokens
    ) {
        ScriptConfig config = getActiveScriptConfig(minMaxTokens);
        return scriptLlmClient.generateRawCompletion(config, systemPrompt, userPrompt, rawContext, language);
    }

    public JsonNode parseJsonResult(String rawText) {
        String clean = scriptLlmClient.extractCleanJsonObject(rawText);
        if (clean == null) {
            return null;
        }
        return scriptLlmClient.readLenientJson(clean);
    }
}
