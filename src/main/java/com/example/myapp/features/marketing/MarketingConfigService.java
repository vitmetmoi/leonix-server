package com.example.myapp.features.marketing;

import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.marketing.dto.MarketingConfigDto;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
public class MarketingConfigService {

    private final MarketingFeatureConfigRepository configRepository;
    private final FfmpegMediaService ffmpegMediaService;

    @Value("${app.marketing.pexels-api-key:}")
    private String envPexelsApiKey;

    @Transactional
    public MarketingFeatureConfig getOrCreateConfig() {
        return configRepository.findByConfigKey(MarketingFeatureConfig.DEFAULT_KEY)
                .orElseGet(() -> configRepository.save(MarketingFeatureConfig.builder()
                        .configKey(MarketingFeatureConfig.DEFAULT_KEY)
                        .bannerBriefCost(new BigDecimal("500.00"))
                        .threadCaptionCost(new BigDecimal("233.00"))
                        .phongcachSceneCost(new BigDecimal("50.00"))
                        .bannerRecommendedModelId("openai-compatible-image")
                        .build()));
    }

    @Transactional
    public MarketingConfigDto getPublicConfig() {
        MarketingFeatureConfig cfg = getOrCreateConfig();
        return MarketingConfigDto.builder()
                .bannerBriefCost(cfg.getBannerBriefCost())
                .threadCaptionCost(cfg.getThreadCaptionCost())
                .phongcachSceneCost(cfg.getPhongcachSceneCost())
                .phongcachScriptCost(cfg.getPhongcachScriptCost() != null ? cfg.getPhongcachScriptCost() : BigDecimal.ZERO)
                .voiceEmotionCost(cfg.getVoiceEmotionCost())
                .bannerRecommendedModelId(cfg.getBannerRecommendedModelId())
                .pexelsConfigured(!resolvePexelsApiKey().isBlank())
                .ffmpegAvailable(ffmpegMediaService.isAvailable())
                .sttConfigured(cfg.getSttEndpointUrl() != null && !cfg.getSttEndpointUrl().isBlank())
                .sttCostPerMinute(cfg.getSttCostPerMinute())
                .phongcachActive(!Boolean.FALSE.equals(cfg.getPhongcachIsActive()))
                .bannerActive(!Boolean.FALSE.equals(cfg.getBannerIsActive()))
                .threadActive(!Boolean.FALSE.equals(cfg.getThreadIsActive()))
                .threadImportEnabled(!Boolean.FALSE.equals(cfg.getThreadImportEnabled()))
                .threadSpeechNormLlmEnabled(!Boolean.FALSE.equals(cfg.getThreadSpeechNormLlmEnabled()))
                .facelessActive(!Boolean.FALSE.equals(cfg.getFacelessIsActive()))
                .facelessMaxScriptChars(cfg.getFacelessMaxScriptChars() != null ? cfg.getFacelessMaxScriptChars() : 5000)
                .facelessSegmentMaxChars(cfg.getFacelessSegmentMaxChars() != null ? cfg.getFacelessSegmentMaxChars() : 220)
                .facelessServerRenderEnabled(!Boolean.FALSE.equals(cfg.getFacelessServerRenderEnabled()))
                .facelessAiAssistEnabled(Boolean.TRUE.equals(cfg.getFacelessAiAssistEnabled()))
                .facelessScriptCost(cfg.getFacelessScriptCost() != null ? cfg.getFacelessScriptCost() : new BigDecimal("100.00"))
                .salesActive(!Boolean.FALSE.equals(cfg.getSalesIsActive()))
                .salesDefaultVideoModelId(cfg.getSalesDefaultVideoModelId())
                .salesDefaultImageModelId(cfg.getSalesDefaultImageModelId())
                .salesVoiceModelId(cfg.getSalesVoiceModelId() != null ? cfg.getSalesVoiceModelId() : "elevenlabs-multilingual-v2")
                .salesMaxScenes(cfg.getSalesMaxScenes() != null ? cfg.getSalesMaxScenes() : 4)
                .build();
    }

    @Transactional
    public MarketingFeatureConfig updatePhongcachConfig(
            String modelId,
            BigDecimal sceneCost,
            Double temperature,
            Integer maxTokens,
            Integer timeoutMs,
            String systemPromptExtra,
            Boolean isActive
    ) {
        return updatePhongcachConfig(modelId, sceneCost, null, temperature, maxTokens, timeoutMs, systemPromptExtra, isActive);
    }

    @Transactional
    public MarketingFeatureConfig updatePhongcachConfig(
            String modelId,
            BigDecimal sceneCost,
            BigDecimal scriptCost,
            Double temperature,
            Integer maxTokens,
            Integer timeoutMs,
            String systemPromptExtra,
            Boolean isActive
    ) {
        MarketingFeatureConfig cfg = getOrCreateConfig();
        cfg.setPhongcachModelId(trimOrNull(modelId));
        if (sceneCost != null) {
            cfg.setPhongcachSceneCost(clampNonNegative(sceneCost));
        }
        if (scriptCost != null) {
            cfg.setPhongcachScriptCost(clampNonNegative(scriptCost));
        }
        if (temperature != null) {
            cfg.setPhongcachTemperature(clampTemp(temperature));
        }
        if (maxTokens != null) {
            cfg.setPhongcachMaxTokens(clampTokens(maxTokens));
        }
        if (timeoutMs != null) {
            cfg.setPhongcachTimeoutMs(clampTimeout(timeoutMs));
        }
        if (systemPromptExtra != null) {
            cfg.setPhongcachSystemPromptExtra(trimOrNull(systemPromptExtra));
        }
        if (isActive != null) {
            cfg.setPhongcachIsActive(isActive);
        }
        return configRepository.save(cfg);
    }

    @Transactional
    public MarketingFeatureConfig updateSalesConfig(
            String llmModelId,
            Double temperature,
            Integer maxTokens,
            Integer timeoutMs,
            String systemPromptExtra,
            String defaultVideoModelId,
            String defaultImageModelId,
            String voiceModelId,
            Integer maxScenes,
            Boolean isActive
    ) {
        MarketingFeatureConfig cfg = getOrCreateConfig();
        cfg.setSalesLlmModelId(trimOrNull(llmModelId));
        if (temperature != null) cfg.setSalesLlmTemperature(clampTemp(temperature));
        if (maxTokens != null) cfg.setSalesLlmMaxTokens(clampTokens(maxTokens));
        if (timeoutMs != null) cfg.setSalesLlmTimeoutMs(clampTimeout(timeoutMs));
        if (systemPromptExtra != null) cfg.setSalesSystemPromptExtra(trimOrNull(systemPromptExtra));
        cfg.setSalesDefaultVideoModelId(trimOrNull(defaultVideoModelId));
        cfg.setSalesDefaultImageModelId(trimOrNull(defaultImageModelId));
        String cleanVoice = trimOrNull(voiceModelId);
        cfg.setSalesVoiceModelId(cleanVoice != null ? cleanVoice : "elevenlabs-multilingual-v2");
        if (maxScenes != null) {
            cfg.setSalesMaxScenes(Math.max(1, Math.min(4, maxScenes)));
        }
        if (isActive != null) {
            cfg.setSalesIsActive(isActive);
        }
        return configRepository.save(cfg);
    }

    @Transactional
    public MarketingFeatureConfig updateBannerConfig(
            String llmModelId,
            Double temperature,
            Integer maxTokens,
            Integer timeoutMs,
            String systemPromptExtra,
            BigDecimal bannerBriefCost,
            String recommendedImageModelId,
            Boolean isActive
    ) {
        MarketingFeatureConfig cfg = getOrCreateConfig();
        cfg.setBannerLlmModelId(trimOrNull(llmModelId));
        if (temperature != null) cfg.setBannerLlmTemperature(clampTemp(temperature));
        if (maxTokens != null) cfg.setBannerLlmMaxTokens(clampTokens(maxTokens));
        if (timeoutMs != null) cfg.setBannerLlmTimeoutMs(clampTimeout(timeoutMs));
        if (systemPromptExtra != null) cfg.setBannerSystemPromptExtra(trimOrNull(systemPromptExtra));
        if (bannerBriefCost != null) cfg.setBannerBriefCost(clampNonNegative(bannerBriefCost));
        String cleanImg = trimOrNull(recommendedImageModelId);
        if (cleanImg != null) {
            cfg.setBannerRecommendedModelId(cleanImg);
        }
        if (isActive != null) {
            cfg.setBannerIsActive(isActive);
        }
        return configRepository.save(cfg);
    }

    @Transactional
    public MarketingFeatureConfig updateThreadConfig(
            String llmModelId,
            Double temperature,
            Integer maxTokens,
            Integer timeoutMs,
            String promptExtra,
            BigDecimal threadCaptionCost,
            Boolean importEnabled,
            Boolean speechNormLlmEnabled,
            Boolean isActive,
            String pexelsApiKey,
            boolean clearPexelsKey
    ) {
        MarketingFeatureConfig cfg = getOrCreateConfig();
        cfg.setThreadLlmModelId(trimOrNull(llmModelId));
        if (temperature != null) cfg.setThreadLlmTemperature(clampTemp(temperature));
        if (maxTokens != null) cfg.setThreadLlmMaxTokens(clampTokens(maxTokens));
        if (timeoutMs != null) cfg.setThreadLlmTimeoutMs(clampTimeout(timeoutMs));
        if (promptExtra != null) cfg.setThreadPromptExtra(trimOrNull(promptExtra));
        if (threadCaptionCost != null) cfg.setThreadCaptionCost(clampNonNegative(threadCaptionCost));
        if (importEnabled != null) cfg.setThreadImportEnabled(importEnabled);
        if (speechNormLlmEnabled != null) cfg.setThreadSpeechNormLlmEnabled(speechNormLlmEnabled);
        if (isActive != null) cfg.setThreadIsActive(isActive);
        applyPexelsKey(cfg, pexelsApiKey, clearPexelsKey);
        return configRepository.save(cfg);
    }

    @Transactional
    public MarketingFeatureConfig updateFacelessConfig(
            Integer maxScriptChars,
            Integer segmentMaxChars,
            Boolean serverRenderEnabled,
            Boolean aiAssistEnabled,
            String llmModelId,
            Double temperature,
            Integer maxTokens,
            Integer timeoutMs,
            BigDecimal scriptCost,
            String promptExtra,
            BigDecimal voiceEmotionCost,
            Boolean isActive,
            String pexelsApiKey,
            boolean clearPexelsKey
    ) {
        MarketingFeatureConfig cfg = getOrCreateConfig();
        if (maxScriptChars != null) {
            cfg.setFacelessMaxScriptChars(Math.max(500, Math.min(20000, maxScriptChars)));
        }
        if (segmentMaxChars != null) {
            cfg.setFacelessSegmentMaxChars(Math.max(80, Math.min(500, segmentMaxChars)));
        }
        if (serverRenderEnabled != null) cfg.setFacelessServerRenderEnabled(serverRenderEnabled);
        if (aiAssistEnabled != null) cfg.setFacelessAiAssistEnabled(aiAssistEnabled);
        cfg.setFacelessLlmModelId(trimOrNull(llmModelId));
        if (temperature != null) cfg.setFacelessLlmTemperature(clampTemp(temperature));
        if (maxTokens != null) cfg.setFacelessLlmMaxTokens(clampTokens(maxTokens));
        if (timeoutMs != null) cfg.setFacelessLlmTimeoutMs(clampTimeout(timeoutMs));
        if (scriptCost != null) cfg.setFacelessScriptCost(clampNonNegative(scriptCost));
        if (promptExtra != null) cfg.setFacelessPromptExtra(trimOrNull(promptExtra));
        if (voiceEmotionCost != null) cfg.setVoiceEmotionCost(clampNonNegative(voiceEmotionCost));
        if (isActive != null) cfg.setFacelessIsActive(isActive);
        applyPexelsKey(cfg, pexelsApiKey, clearPexelsKey);
        return configRepository.save(cfg);
    }

    private static void applyPexelsKey(MarketingFeatureConfig cfg, String apiKey, boolean clearApiKey) {
        if (clearApiKey) {
            cfg.setPexelsApiKeyEncrypted(null);
        } else if (apiKey != null && !apiKey.isBlank()) {
            cfg.setPexelsApiKeyEncrypted(apiKey.trim());
        }
    }

    private static String trimOrNull(String v) {
        return v != null && !v.isBlank() ? v.trim() : null;
    }

    private static BigDecimal clampNonNegative(BigDecimal v) {
        return v.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : v;
    }

    private static double clampTemp(double v) {
        return Math.max(0.0, Math.min(2.0, v));
    }

    private static int clampTokens(int v) {
        return Math.max(512, Math.min(32768, v));
    }

    private static int clampTimeout(int v) {
        return Math.max(5000, Math.min(1800000, v));
    }

    @Transactional
    public MarketingFeatureConfig updateSttConfig(
            String endpointUrl,
            String apiKey,
            boolean clearApiKey,
            String sttModel,
            BigDecimal costPerMinute
    ) {
        MarketingFeatureConfig cfg = getOrCreateConfig();
        cfg.setSttEndpointUrl(endpointUrl != null && !endpointUrl.isBlank() ? endpointUrl.trim() : null);
        if (clearApiKey) {
            cfg.setSttApiKeyEncrypted(null);
        } else if (apiKey != null && !apiKey.isBlank()) {
            cfg.setSttApiKeyEncrypted(apiKey.trim());
        }
        cfg.setSttModel(sttModel != null && !sttModel.isBlank() ? sttModel.trim() : "whisper-1");
        if (costPerMinute != null) {
            cfg.setSttCostPerMinute(costPerMinute.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : costPerMinute);
        } else {
            cfg.setSttCostPerMinute(BigDecimal.ZERO);
        }
        return configRepository.save(cfg);
    }

    public String resolvePexelsApiKey() {
        MarketingFeatureConfig cfg = configRepository.findByConfigKey(MarketingFeatureConfig.DEFAULT_KEY).orElse(null);
        if (cfg != null && cfg.getPexelsApiKeyEncrypted() != null && !cfg.getPexelsApiKeyEncrypted().isBlank()) {
            return cfg.getPexelsApiKeyEncrypted().trim();
        }
        return envPexelsApiKey != null ? envPexelsApiKey.trim() : "";
    }
}
