package com.example.myapp.features.sales;

import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.gateway.AiModel;
import com.example.myapp.features.gateway.AiModelRepository;
import com.example.myapp.features.marketing.GatewayModelLookupHelper;
import com.example.myapp.features.marketing.MarketingConfigService;
import com.example.myapp.features.marketing.MarketingFeatureConfig;
import com.example.myapp.features.sales.dto.AdminSalesDtos.*;
import com.example.myapp.features.sales.dto.CreateSalesStoryboardRequest;
import com.example.myapp.features.script.ScriptConfig;
import com.example.myapp.features.script.ScriptLlmClient;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AdminSalesService {

    private final MarketingConfigService marketingConfigService;
    private final GatewayModelLookupHelper gatewayLookup;
    private final SalesStoryboardRepository storyboardRepository;
    private final AiModelRepository aiModelRepository;
    private final ScriptLlmClient scriptLlmClient;

    @Transactional
    public AdminSalesConfigResponse getConfig() {
        MarketingFeatureConfig cfg = marketingConfigService.getOrCreateConfig();
        return mapConfigResponse(cfg);
    }

    @Transactional
    public AdminSalesConfigResponse updateConfig(AdminSalesConfigRequest req) {
        AiModel llmModel = gatewayLookup.requireExistingModel(req.getModelId());
        gatewayLookup.requireOptionalModel(req.getDefaultVideoModelId());
        gatewayLookup.requireOptionalModel(req.getDefaultImageModelId());

        MarketingFeatureConfig saved = marketingConfigService.updateSalesConfig(
                llmModel.getId(),
                req.getTemperature(),
                req.getMaxTokens(),
                req.getTimeoutMs(),
                req.getSystemPromptExtra(),
                req.getDefaultVideoModelId(),
                req.getDefaultImageModelId(),
                req.getVoiceModelId(),
                req.getMaxScenes(),
                req.getIsActive()
        );
        return mapConfigResponse(saved);
    }

    public AdminSalesTestResponse testConfig(AdminSalesTestRequest req) {
        MarketingFeatureConfig cfg = marketingConfigService.getOrCreateConfig();
        String effectiveModelId = gatewayLookup.requireEffectiveLlmModelId(
                cfg.getSalesLlmModelId(), "Video Bán Hàng AI");

        ScriptConfig llmCfg = ScriptConfig.builder()
                .configKey("SALES_TEST")
                .modelId(effectiveModelId)
                .temperature(cfg.getSalesLlmTemperature() != null ? cfg.getSalesLlmTemperature() : 0.75)
                .maxTokens(cfg.getSalesLlmMaxTokens() != null ? cfg.getSalesLlmMaxTokens() : 4096)
                .timeoutMs(cfg.getSalesLlmTimeoutMs() != null ? cfg.getSalesLlmTimeoutMs() : 120000)
                .isActive(true)
                .build();

        String product = req != null && req.getProductName() != null && !req.getProductName().isBlank()
                ? req.getProductName().trim() : "Serum Vitamin C sáng da LeoNix 30ml";
        String usp = req != null && req.getUspText() != null && !req.getUspText().isBlank()
                ? req.getUspText().trim() : "Thẩm thấu nhanh trong 5 giây, không nhờn rít, phù hợp da nhạy cảm.";
        String price = req != null && req.getSellingPrice() != null ? req.getSellingPrice().trim() : "299.000";
        String style = req != null && req.getScriptStyle() != null && !req.getScriptStyle().isBlank()
                ? req.getScriptStyle().trim() : "ugc-review";
        int scenesCount = req != null && req.getSceneCount() != null
                ? Math.max(1, Math.min(4, req.getSceneCount())) : 2;

        CreateSalesStoryboardRequest sampleReq = CreateSalesStoryboardRequest.builder()
                .productName(product)
                .sellingPrice(price)
                .uspText(usp)
                .scriptStyle(style)
                .templateId("hook-sp-benefit-cta")
                .sceneCount(scenesCount)
                .voiceId("nu-mien-bac")
                .build();

        String sysPrompt = SalesPromptCatalog.buildSystemPrompt(cfg.getSalesSystemPromptExtra());
        String userPrompt = SalesPromptCatalog.buildUserPrompt(sampleReq, 10);

        long start = System.currentTimeMillis();
        ScriptLlmClient.RawCompletionResult raw = scriptLlmClient.generateRawCompletion(
                llmCfg, sysPrompt, userPrompt, product, "vi", true);
        long elapsed = Math.max(1L, System.currentTimeMillis() - start);

        String cleanJson = scriptLlmClient.extractCleanJsonObject(raw.text());
        JsonNode parsed = cleanJson != null ? scriptLlmClient.readLenientJson(cleanJson) : null;
        boolean validJson = parsed != null && parsed.path("scenes").isArray() && !parsed.path("scenes").isEmpty();

        AiModel model = aiModelRepository.findById(effectiveModelId).orElse(null);

        return AdminSalesTestResponse.builder()
                .modelId(effectiveModelId)
                .provider(model != null ? model.getProvider() : null)
                .upstreamName(raw.upstreamName())
                .durationMs(elapsed)
                .validJson(validJson)
                .hookHeadline(parsed != null ? parsed.path("hookHeadline").asText("") : "")
                .sceneCount(parsed != null && parsed.path("scenes").isArray() ? parsed.path("scenes").size() : 0)
                .rawPreview(cleanJson != null ? cleanJson : raw.text())
                .build();
    }

    @Transactional(readOnly = true)
    public AdminSalesStoryboardsPage listStoryboards(
            String query,
            String status,
            String step,
            String generatedBy,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = (size > 0 && size <= 100) ? size : 25;
        Page<SalesStoryboard> resultPage = storyboardRepository.searchAdminStoryboards(
                query != null ? query.trim() : null,
                status != null ? status.trim() : null,
                step != null ? step.trim() : null,
                generatedBy != null ? generatedBy.trim() : null,
                PageRequest.of(safePage, safeSize)
        );

        List<AdminSalesStoryboardItem> items = resultPage.getContent().stream()
                .map(this::mapStoryboardItem)
                .toList();

        long rendering = storyboardRepository.countByStatus("RENDERING")
                + storyboardRepository.countByStatus("GENERATING_STILLS")
                + storyboardRepository.countByStatus("QUEUED");

        return AdminSalesStoryboardsPage.builder()
                .items(items)
                .totalItems(resultPage.getTotalElements())
                .totalPages(resultPage.getTotalPages())
                .page(resultPage.getNumber())
                .size(resultPage.getSize())
                .totalStoryboards(storyboardRepository.count())
                .renderingCount(rendering)
                .completedCount(storyboardRepository.countByStatus("COMPLETED"))
                .failedCount(storyboardRepository.countByStatus("FAILED") + storyboardRepository.countByStatus("PARTIAL"))
                .draftCount(storyboardRepository.countByStatus("DRAFT"))
                .build();
    }

    @Transactional
    public AdminSalesStoryboardItem markStoryboardFailed(String storyboardUuid, String reason) {
        SalesStoryboard sb = storyboardRepository.findByStoryboardUuid(storyboardUuid)
                .orElseThrow(() -> new ResourceNotFoundException("SalesStoryboard", "storyboardUuid", storyboardUuid));
        String msg = reason != null && !reason.isBlank()
                ? reason.trim()
                : "Quản trị viên đánh dấu dừng tác vụ bị treo.";
        sb.setStatus("FAILED");
        sb.setFinalVideoError(msg);
        SalesStoryboard saved = storyboardRepository.save(sb);
        return mapStoryboardItem(saved);
    }

    private AdminSalesConfigResponse mapConfigResponse(MarketingFeatureConfig cfg) {
        GatewayModelLookupHelper.GatewayModelInfo info = gatewayLookup.resolveLlmGatewayInfo(cfg.getSalesLlmModelId());
        return AdminSalesConfigResponse.builder()
                .modelId(info.modelId())
                .modelName(info.modelName())
                .provider(info.provider())
                .serviceType(info.serviceType())
                .dispatchGroupId(info.dispatchGroupId())
                .dispatchGroupCode(info.dispatchGroupCode())
                .dispatchGroupName(info.dispatchGroupName())
                .activeUpstreamsCount(info.activeUpstreamsCount())
                .modelExists(info.modelExists())
                .modelActive(info.modelActive())
                .modelMaintenance(info.modelMaintenance())
                .inheritedFromScripts(info.inheritedFromScripts())
                .temperature(cfg.getSalesLlmTemperature() != null ? cfg.getSalesLlmTemperature() : 0.75)
                .maxTokens(cfg.getSalesLlmMaxTokens() != null ? cfg.getSalesLlmMaxTokens() : 4096)
                .timeoutMs(cfg.getSalesLlmTimeoutMs() != null ? cfg.getSalesLlmTimeoutMs() : 120000)
                .systemPromptExtra(cfg.getSalesSystemPromptExtra() != null ? cfg.getSalesSystemPromptExtra() : "")
                .defaultVideoModelId(cfg.getSalesDefaultVideoModelId() != null ? cfg.getSalesDefaultVideoModelId() : "")
                .defaultImageModelId(cfg.getSalesDefaultImageModelId() != null ? cfg.getSalesDefaultImageModelId() : "")
                .voiceModelId(cfg.getSalesVoiceModelId() != null ? cfg.getSalesVoiceModelId() : "elevenlabs-multilingual-v2")
                .maxScenes(cfg.getSalesMaxScenes() != null ? cfg.getSalesMaxScenes() : 4)
                .isActive(!Boolean.FALSE.equals(cfg.getSalesIsActive()))
                .updatedAt(cfg.getUpdatedAt())
                .build();
    }

    private AdminSalesStoryboardItem mapStoryboardItem(SalesStoryboard sb) {
        return AdminSalesStoryboardItem.builder()
                .storyboardUuid(sb.getStoryboardUuid())
                .userEmail(sb.getUser() != null ? sb.getUser().getEmail() : "")
                .productName(sb.getProductName())
                .productUrl(sb.getProductUrl())
                .scriptStyle(sb.getScriptStyle())
                .templateId(sb.getTemplateId())
                .templateTitle(sb.getTemplateTitle())
                .sceneCount(sb.getSceneCount())
                .videoModelId(sb.getVideoModelId())
                .videoModelName(sb.getVideoModelName())
                .voiceId(sb.getVoiceId())
                .duration(sb.getDuration())
                .resolution(sb.getResolution())
                .aspectRatio(sb.getAspectRatio())
                .generatedBy(sb.getGeneratedBy())
                .status(sb.getStatus())
                .currentStep(sb.getCurrentStep())
                .estimatedCost(sb.getEstimatedCost())
                .hookHeadline(sb.getHookHeadline())
                .aiNote(sb.getAiNote())
                .finalVideoUrl(sb.getFinalVideoUrl())
                .finalVideoError(sb.getFinalVideoError())
                .scenesJson(sb.getScenesJson())
                .createdAt(sb.getCreatedAt())
                .updatedAt(sb.getUpdatedAt())
                .build();
    }
}
