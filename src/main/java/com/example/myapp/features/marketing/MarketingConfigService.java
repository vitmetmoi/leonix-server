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
                .voiceEmotionCost(cfg.getVoiceEmotionCost())
                .bannerRecommendedModelId(cfg.getBannerRecommendedModelId())
                .pexelsConfigured(!resolvePexelsApiKey().isBlank())
                .ffmpegAvailable(ffmpegMediaService.isAvailable())
                .sttConfigured(cfg.getSttEndpointUrl() != null && !cfg.getSttEndpointUrl().isBlank())
                .sttCostPerMinute(cfg.getSttCostPerMinute())
                .build();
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
