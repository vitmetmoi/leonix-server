package com.example.myapp.features.marketing;

import com.example.myapp.features.gateway.AiModel;
import com.example.myapp.features.gateway.AiModelRepository;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.marketing.dto.AdminMarketingFeaturesDtos.*;
import com.example.myapp.features.marketing.dto.PexelsSearchResponseDto;
import com.example.myapp.features.marketing.dto.ThreadPostDto;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.features.music.MusicTrackRepository;
import com.example.myapp.features.script.ScriptConfig;
import com.example.myapp.features.script.ScriptLlmClient;
import com.example.myapp.features.voice.AiVoiceRepository;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AdminMarketingFeaturesService {

    private final MarketingConfigService configService;
    private final GatewayModelLookupHelper gatewayLookup;
    private final WorkspaceRunService workspaceRunService;
    private final MarketingWorkspaceDraftRepository draftRepository;
    private final MarketingMediaService marketingMediaService;
    private final ThreadImportService threadImportService;
    private final FfmpegMediaService ffmpegMediaService;
    private final AiModelRepository aiModelRepository;
    private final ScriptLlmClient scriptLlmClient;
    private final MarketingLlmHelper llmHelper;
    private final AiVoiceRepository aiVoiceRepository;
    private final MusicTrackRepository musicTrackRepository;

    // ==================== BANNER (/studio/banner) ====================

    @Transactional
    public AdminBannerConfigResponse getBannerConfig() {
        return mapBannerConfig(configService.getOrCreateConfig());
    }

    @Transactional
    public AdminBannerConfigResponse updateBannerConfig(AdminBannerConfigRequest req) {
        AiModel llmModel = gatewayLookup.requireExistingModel(req.getModelId());
        gatewayLookup.requireOptionalModel(req.getRecommendedImageModelId());

        MarketingFeatureConfig saved = configService.updateBannerConfig(
                llmModel.getId(),
                req.getTemperature(),
                req.getMaxTokens(),
                req.getTimeoutMs(),
                req.getSystemPromptExtra(),
                req.getBriefCost(),
                req.getRecommendedImageModelId(),
                req.getIsActive()
        );
        return mapBannerConfig(saved);
    }

    public AdminBannerTestResponse testBannerConfig(AdminBannerTestRequest req) {
        MarketingFeatureConfig cfg = configService.getOrCreateConfig();
        String modelId = gatewayLookup.requireEffectiveLlmModelId(cfg.getBannerLlmModelId(), "AI Banner Quảng Cáo");
        ScriptConfig llmCfg = buildTestScriptConfig("BANNER_TEST", modelId,
                cfg.getBannerLlmTemperature(), cfg.getBannerLlmMaxTokens(), cfg.getBannerLlmTimeoutMs(), 2048, 90000);

        String product = nonBlank(req != null ? req.getProduct() : null, "Tai nghe chống ồn Studio Pro X2");
        String brand = nonBlank(req != null ? req.getBrand() : null, "LEONIX AUDIO");
        String notes = nonBlank(req != null ? req.getNotes() : null, "Giảm 30% cuối tuần, bảo hành 24 tháng, giao nhanh 2h");

        String sysPrompt = BannerAdService.buildBannerSystemPrompt(cfg.getBannerSystemPromptExtra());
        String userPrompt = "Thông tin brief banner quảng cáo:\n"
                + "- Sản phẩm: " + product + "\n"
                + "- Brand / Shop: " + brand + "\n"
                + "- Mô tả & ưu đãi thêm: " + notes + "\n"
                + "\nHãy tạo caption đăng bài thuyết phục, hashtag liên quan và prompt thiết kế ảnh banner infographic sắc nét.";

        long start = System.currentTimeMillis();
        ScriptLlmClient.RawCompletionResult raw = scriptLlmClient.generateRawCompletion(
                llmCfg, sysPrompt, userPrompt, product + " | " + brand, "vi", true);
        long elapsed = Math.max(1L, System.currentTimeMillis() - start);

        JsonNode root = llmHelper.parseJsonResult(raw.text());
        String caption = root != null ? root.path("caption").asText("").trim() : "";
        String visualPrompt = root != null ? root.path("visualDesignPrompt").asText("").trim() : "";
        List<String> hashtags = new ArrayList<>();
        if (root != null && root.path("hashtags").isArray()) {
            root.path("hashtags").forEach(h -> {
                String t = h.asText("").trim();
                if (!t.isBlank()) hashtags.add(t);
            });
        }
        AiModel model = aiModelRepository.findById(modelId).orElse(null);

        return AdminBannerTestResponse.builder()
                .modelId(modelId)
                .provider(model != null ? model.getProvider() : null)
                .upstreamName(raw.upstreamName())
                .durationMs(elapsed)
                .validJson(!caption.isBlank() && !visualPrompt.isBlank())
                .caption(caption)
                .hashtags(hashtags)
                .visualDesignPrompt(visualPrompt)
                .rawPreview(raw.text())
                .build();
    }

    // ==================== THREAD (/studio/thread) ====================

    @Transactional
    public AdminThreadConfigResponse getThreadConfig() {
        return mapThreadConfig(configService.getOrCreateConfig());
    }

    @Transactional
    public AdminThreadConfigResponse updateThreadConfig(AdminThreadConfigRequest req) {
        AiModel llmModel = gatewayLookup.requireExistingModel(req.getModelId());
        MarketingFeatureConfig saved = configService.updateThreadConfig(
                llmModel.getId(),
                req.getTemperature(),
                req.getMaxTokens(),
                req.getTimeoutMs(),
                req.getPromptExtra(),
                req.getThreadCaptionCost(),
                req.getImportEnabled(),
                req.getSpeechNormLlmEnabled(),
                req.getIsActive(),
                req.getPexelsApiKey(),
                Boolean.TRUE.equals(req.getClearPexelsKey())
        );
        return mapThreadConfig(saved);
    }

    public AdminThreadTestResponse testThreadConfig(AdminThreadTestRequest req) {
        MarketingFeatureConfig cfg = configService.getOrCreateConfig();
        String modelId = gatewayLookup.requireEffectiveLlmModelId(cfg.getThreadLlmModelId(), "Threads Video");
        ScriptConfig llmCfg = buildTestScriptConfig("THREAD_TEST", modelId,
                cfg.getThreadLlmTemperature(), cfg.getThreadLlmMaxTokens(), cfg.getThreadLlmTimeoutMs(), 2048, 90000);

        String sample = nonBlank(req != null ? req.getSampleText() : null,
                "Năm nay làm freelance có ổn không mn? Link tham khảo https://example.com #freelance #review");

        String capSys = ThreadImportService.buildCaptionSystemPrompt(cfg.getThreadPromptExtra());
        String normSys = ThreadImportService.buildSpeechNormSystemPrompt(cfg.getThreadPromptExtra());

        long start = System.currentTimeMillis();
        ScriptLlmClient.RawCompletionResult capRaw = scriptLlmClient.generateRawCompletion(
                llmCfg, capSys, "Nội dung các đoạn trong video:\n- " + sample, sample, "vi", true);

        List<String> normalized = List.of(sample);
        try {
            String normUser = "{\"texts\":[" + new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(sample) + "]}";
            ScriptLlmClient.RawCompletionResult normRaw = scriptLlmClient.generateRawCompletion(
                    llmCfg, normSys, normUser, sample, "vi", true);
            JsonNode normJson = llmHelper.parseJsonResult(normRaw.text());
            if (normJson != null && normJson.path("texts").isArray()) {
                List<String> parsed = new ArrayList<>();
                normJson.path("texts").forEach(n -> parsed.add(n.asText("")));
                if (!parsed.isEmpty()) normalized = parsed;
            }
        } catch (Exception ignored) {
        }
        long elapsed = Math.max(1L, System.currentTimeMillis() - start);

        JsonNode capJson = llmHelper.parseJsonResult(capRaw.text());
        String caption = capJson != null ? capJson.path("caption").asText("").trim() : "";
        if (caption.isBlank()) caption = capRaw.text();
        AiModel model = aiModelRepository.findById(modelId).orElse(null);

        return AdminThreadTestResponse.builder()
                .modelId(modelId)
                .provider(model != null ? model.getProvider() : null)
                .upstreamName(capRaw.upstreamName())
                .durationMs(elapsed)
                .normalizedTexts(normalized)
                .caption(caption)
                .rawPreview(capRaw.text())
                .build();
    }

    public AdminThreadScrapeTestResponse testThreadScrape(String url) {
        ThreadPostDto dto = threadImportService.importPublicThread(url, true);
        int imgs = dto.getPost() != null && dto.getPost().getImages() != null ? dto.getPost().getImages().size() : 0;
        return AdminThreadScrapeTestResponse.builder()
                .url(dto.getUrl())
                .username(dto.getPost() != null ? dto.getPost().getUsername() : "")
                .mainText(dto.getPost() != null ? dto.getPost().getText() : "")
                .replyCount(dto.getReplies() != null ? dto.getReplies().size() : 0)
                .imageCount(imgs)
                .warnings(dto.getImportWarnings())
                .build();
    }

    // ==================== FACELESS (/studio/faceless) ====================

    @Transactional
    public AdminFacelessConfigResponse getFacelessConfig() {
        return mapFacelessConfig(configService.getOrCreateConfig());
    }

    @Transactional
    public AdminFacelessConfigResponse updateFacelessConfig(AdminFacelessConfigRequest req) {
        String cleanModelId = null;
        if (req.getModelId() != null && !req.getModelId().isBlank()) {
            cleanModelId = gatewayLookup.requireExistingModel(req.getModelId()).getId();
        }
        MarketingFeatureConfig saved = configService.updateFacelessConfig(
                req.getMaxScriptChars(),
                req.getSegmentMaxChars(),
                req.getServerRenderEnabled(),
                req.getAiAssistEnabled(),
                cleanModelId,
                req.getTemperature(),
                req.getMaxTokens(),
                req.getTimeoutMs(),
                req.getScriptCost(),
                req.getPromptExtra(),
                req.getVoiceEmotionCost(),
                req.getIsActive(),
                req.getPexelsApiKey(),
                Boolean.TRUE.equals(req.getClearPexelsKey())
        );
        return mapFacelessConfig(saved);
    }

    public AdminFacelessTestResponse testFacelessConfig(AdminFacelessTestRequest req) {
        MarketingFeatureConfig cfg = configService.getOrCreateConfig();
        String modelId = gatewayLookup.requireEffectiveLlmModelId(cfg.getFacelessLlmModelId(), "Faceless Video");
        ScriptConfig llmCfg = buildTestScriptConfig("FACELESS_TEST", modelId,
                cfg.getFacelessLlmTemperature(), cfg.getFacelessLlmMaxTokens(), cfg.getFacelessLlmTimeoutMs(), 2048, 90000);

        int maxChars = cfg.getFacelessMaxScriptChars() != null ? cfg.getFacelessMaxScriptChars() : 5000;
        String topic = nonBlank(req != null ? req.getTopic() : null,
                "3 thói quen buổi sáng giúp tăng gấp đôi hiệu suất làm việc");
        String sysPrompt = FacelessScriptService.buildFacelessSystemPrompt(maxChars, cfg.getFacelessPromptExtra());

        long start = System.currentTimeMillis();
        ScriptLlmClient.RawCompletionResult raw = scriptLlmClient.generateRawCompletion(
                llmCfg, sysPrompt, "Viết kịch bản lời kể Faceless cho chủ đề sau:\n" + topic, topic, "vi", true);
        long elapsed = Math.max(1L, System.currentTimeMillis() - start);

        JsonNode root = llmHelper.parseJsonResult(raw.text());
        String script = root != null ? root.path("script").asText("").trim() : "";
        if (script.isBlank()) script = raw.text() != null ? raw.text().trim() : "";
        AiModel model = aiModelRepository.findById(modelId).orElse(null);

        return AdminFacelessTestResponse.builder()
                .modelId(modelId)
                .provider(model != null ? model.getProvider() : null)
                .upstreamName(raw.upstreamName())
                .durationMs(elapsed)
                .charCount(script.length())
                .scriptPreview(script)
                .build();
    }

    // ==================== SHARED RUNS & PEXELS TEST ====================

    @Transactional(readOnly = true)
    public AdminMarketingRunsPage listRunsForKinds(
            List<String> kinds,
            String query,
            String status,
            int page,
            int size
    ) {
        Page<WorkspaceRun> resultPage = workspaceRunService.searchAdminRuns(query, null, kinds, status, page, size);
        List<AdminMarketingRunItem> items = resultPage.getContent().stream()
                .map(this::mapRunItem)
                .toList();

        long running = workspaceRunService.countByKindsAndStatus(kinds, "RUNNING")
                + workspaceRunService.countByKindsAndStatus(kinds, "QUEUED");

        return AdminMarketingRunsPage.builder()
                .items(items)
                .totalItems(resultPage.getTotalElements())
                .totalPages(resultPage.getTotalPages())
                .page(resultPage.getNumber())
                .size(resultPage.getSize())
                .totalRuns(workspaceRunService.countByKinds(kinds))
                .runningCount(running)
                .doneCount(workspaceRunService.countByKindsAndStatus(kinds, "DONE"))
                .failedCount(workspaceRunService.countByKindsAndStatus(kinds, "FAILED"))
                .cancelledCount(workspaceRunService.countByKindsAndStatus(kinds, "CANCELLED"))
                .build();
    }

    public WorkspaceRunDto cancelRun(String runUuid) {
        return workspaceRunService.cancelRunByAdmin(runUuid);
    }

    public AdminPexelsTestResponse testPexels(String candidateKey) {
        String effective = (candidateKey != null && !candidateKey.isBlank())
                ? candidateKey.trim()
                : configService.resolvePexelsApiKey();
        if (effective.isBlank()) {
            return AdminPexelsTestResponse.builder()
                    .configured(false)
                    .ok(false)
                    .videosFound(0)
                    .message("Chưa cấu hình PEXELS_API_KEY trong DB hoặc biến môi trường.")
                    .build();
        }
        PexelsSearchResponseDto res = marketingMediaService.searchPexelsVideos("city night", 1, effective);
        int count = res.getVideos() != null ? res.getVideos().size() : 0;
        boolean ok = count > 0 || (res.getNote() == null || res.getNote().isBlank());
        return AdminPexelsTestResponse.builder()
                .configured(res.isApiKeyConfigured())
                .ok(ok)
                .videosFound(count)
                .message(ok
                        ? "Kết nối Pexels API thành công (" + count + " video mẫu trả về)."
                        : res.getNote())
                .build();
    }

    // ==================== MAPPERS ====================

    private AdminBannerConfigResponse mapBannerConfig(MarketingFeatureConfig cfg) {
        return AdminBannerConfigResponse.builder()
                .gateway(toGatewaySummary(gatewayLookup.resolveLlmGatewayInfo(cfg.getBannerLlmModelId())))
                .temperature(cfg.getBannerLlmTemperature() != null ? cfg.getBannerLlmTemperature() : 0.75)
                .maxTokens(cfg.getBannerLlmMaxTokens() != null ? cfg.getBannerLlmMaxTokens() : 2048)
                .timeoutMs(cfg.getBannerLlmTimeoutMs() != null ? cfg.getBannerLlmTimeoutMs() : 90000)
                .systemPromptExtra(cfg.getBannerSystemPromptExtra() != null ? cfg.getBannerSystemPromptExtra() : "")
                .briefCost(cfg.getBannerBriefCost() != null ? cfg.getBannerBriefCost() : new BigDecimal("500.00"))
                .recommendedImageModelId(cfg.getBannerRecommendedModelId() != null ? cfg.getBannerRecommendedModelId() : "")
                .isActive(!Boolean.FALSE.equals(cfg.getBannerIsActive()))
                .updatedAt(cfg.getUpdatedAt())
                .build();
    }

    private AdminThreadConfigResponse mapThreadConfig(MarketingFeatureConfig cfg) {
        String pexelsRaw = configService.resolvePexelsApiKey();
        return AdminThreadConfigResponse.builder()
                .gateway(toGatewaySummary(gatewayLookup.resolveLlmGatewayInfo(cfg.getThreadLlmModelId())))
                .temperature(cfg.getThreadLlmTemperature() != null ? cfg.getThreadLlmTemperature() : 0.75)
                .maxTokens(cfg.getThreadLlmMaxTokens() != null ? cfg.getThreadLlmMaxTokens() : 2048)
                .timeoutMs(cfg.getThreadLlmTimeoutMs() != null ? cfg.getThreadLlmTimeoutMs() : 90000)
                .promptExtra(cfg.getThreadPromptExtra() != null ? cfg.getThreadPromptExtra() : "")
                .threadCaptionCost(cfg.getThreadCaptionCost() != null ? cfg.getThreadCaptionCost() : new BigDecimal("233.00"))
                .importEnabled(!Boolean.FALSE.equals(cfg.getThreadImportEnabled()))
                .speechNormLlmEnabled(!Boolean.FALSE.equals(cfg.getThreadSpeechNormLlmEnabled()))
                .isActive(!Boolean.FALSE.equals(cfg.getThreadIsActive()))
                .pexelsConfigured(!pexelsRaw.isBlank())
                .pexelsKeyMasked(maskSecret(pexelsRaw))
                .ffmpegAvailable(ffmpegMediaService.isAvailable())
                .updatedAt(cfg.getUpdatedAt())
                .build();
    }

    private AdminFacelessConfigResponse mapFacelessConfig(MarketingFeatureConfig cfg) {
        String pexelsRaw = configService.resolvePexelsApiKey();
        return AdminFacelessConfigResponse.builder()
                .maxScriptChars(cfg.getFacelessMaxScriptChars() != null ? cfg.getFacelessMaxScriptChars() : 5000)
                .segmentMaxChars(cfg.getFacelessSegmentMaxChars() != null ? cfg.getFacelessSegmentMaxChars() : 220)
                .serverRenderEnabled(!Boolean.FALSE.equals(cfg.getFacelessServerRenderEnabled()))
                .aiAssistEnabled(Boolean.TRUE.equals(cfg.getFacelessAiAssistEnabled()))
                .gateway(toGatewaySummary(gatewayLookup.resolveLlmGatewayInfo(cfg.getFacelessLlmModelId())))
                .temperature(cfg.getFacelessLlmTemperature() != null ? cfg.getFacelessLlmTemperature() : 0.75)
                .maxTokens(cfg.getFacelessLlmMaxTokens() != null ? cfg.getFacelessLlmMaxTokens() : 2048)
                .timeoutMs(cfg.getFacelessLlmTimeoutMs() != null ? cfg.getFacelessLlmTimeoutMs() : 90000)
                .scriptCost(cfg.getFacelessScriptCost() != null ? cfg.getFacelessScriptCost() : new BigDecimal("100.00"))
                .promptExtra(cfg.getFacelessPromptExtra() != null ? cfg.getFacelessPromptExtra() : "")
                .voiceEmotionCost(cfg.getVoiceEmotionCost() != null ? cfg.getVoiceEmotionCost() : new BigDecimal("99.00"))
                .isActive(!Boolean.FALSE.equals(cfg.getFacelessIsActive()))
                .pexelsConfigured(!pexelsRaw.isBlank())
                .pexelsKeyMasked(maskSecret(pexelsRaw))
                .ffmpegAvailable(ffmpegMediaService.isAvailable())
                .activeDraftsCount(draftRepository.countByWorkspaceKey("faceless-content"))
                .activeVoicesCount(aiVoiceRepository.countByIsActiveTrue())
                .activeMusicCount(musicTrackRepository.countByIsActiveTrue())
                .updatedAt(cfg.getUpdatedAt())
                .build();
    }

    private AdminMarketingRunItem mapRunItem(WorkspaceRun run) {
        return AdminMarketingRunItem.builder()
                .runUuid(run.getRunUuid())
                .userEmail(run.getUser() != null ? run.getUser().getEmail() : "")
                .kind(run.getKind())
                .status(run.getStatus())
                .stage(run.getStage())
                .costCredits(run.getCostCredits())
                .refunded(run.getRefunded())
                .errorMessage(run.getErrorMessage())
                .inputSummary(truncateText(run.getInputJson(), 150))
                .resultSummary(truncateText(run.getResultJson(), 150))
                .rawResultJson(run.getResultJson())
                .createdAt(run.getCreatedAt())
                .finishedAt(run.getFinishedAt())
                .build();
    }

    private static AdminGatewayLlmSummary toGatewaySummary(GatewayModelLookupHelper.GatewayModelInfo info) {
        return AdminGatewayLlmSummary.builder()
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
                .build();
    }

    private static ScriptConfig buildTestScriptConfig(
            String key,
            String modelId,
            Double temp,
            Integer tokens,
            Integer timeout,
            int defTokens,
            int defTimeout
    ) {
        return ScriptConfig.builder()
                .configKey(key)
                .modelId(modelId)
                .temperature(temp != null ? temp : 0.75)
                .maxTokens(tokens != null ? tokens : defTokens)
                .timeoutMs(timeout != null ? timeout : defTimeout)
                .isActive(true)
                .build();
    }

    private static String nonBlank(String raw, String fallback) {
        return raw != null && !raw.isBlank() ? raw.trim() : fallback;
    }

    private static String maskSecret(String secret) {
        if (secret == null || secret.isBlank()) return "";
        String s = secret.trim();
        if (s.length() <= 8) return "****" + s.substring(Math.max(0, s.length() - 2));
        return s.substring(0, 4) + "..." + s.substring(s.length() - 4);
    }

    private static String truncateText(String raw, int max) {
        if (raw == null || raw.isBlank()) return "";
        String compact = raw.replaceAll("\\s+", " ").trim();
        return compact.length() > max ? compact.substring(0, max - 3) + "..." : compact;
    }
}
