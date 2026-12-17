package com.example.myapp.features.marketing;

import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.gateway.AiCapability;
import com.example.myapp.features.gateway.AiDispatchGroup;
import com.example.myapp.features.gateway.AiModel;
import com.example.myapp.features.gateway.AiModelRepository;
import com.example.myapp.features.gateway.AiUpstreamEndpointRepository;
import com.example.myapp.features.marketing.dto.AdminPhongcachDtos.*;
import com.example.myapp.features.marketing.dto.PhongcachActionDtos.*;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.features.script.ScriptConfig;
import com.example.myapp.features.script.ScriptConfigRepository;
import com.example.myapp.features.script.ScriptLlmClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

@Service
public class AdminPhongcachService {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private static final List<String> PHONGCACH_KINDS = List.of(
            "scene_write", "scene_repair", "scene_script_plan", "scene_segment_edit"
    );

    private final MarketingConfigService configService;
    private final WorkspaceRunService workspaceRunService;
    private final StyleSceneValidator styleSceneValidator;
    private final AiModelRepository aiModelRepository;
    private final AiUpstreamEndpointRepository upstreamEndpointRepository;
    private final ScriptConfigRepository scriptConfigRepository;
    private final ScriptLlmClient scriptLlmClient;
    private final StyleTemplateRepository styleTemplateRepository;

    public AdminPhongcachService(
            MarketingConfigService configService,
            WorkspaceRunService workspaceRunService,
            StyleSceneValidator styleSceneValidator,
            AiModelRepository aiModelRepository,
            AiUpstreamEndpointRepository upstreamEndpointRepository,
            ScriptConfigRepository scriptConfigRepository,
            ScriptLlmClient scriptLlmClient
    ) {
        this(configService, workspaceRunService, styleSceneValidator, aiModelRepository,
                upstreamEndpointRepository, scriptConfigRepository, scriptLlmClient, null);
    }

    @Autowired
    public AdminPhongcachService(
            MarketingConfigService configService,
            WorkspaceRunService workspaceRunService,
            StyleSceneValidator styleSceneValidator,
            AiModelRepository aiModelRepository,
            AiUpstreamEndpointRepository upstreamEndpointRepository,
            ScriptConfigRepository scriptConfigRepository,
            ScriptLlmClient scriptLlmClient,
            StyleTemplateRepository styleTemplateRepository
    ) {
        this.configService = configService;
        this.workspaceRunService = workspaceRunService;
        this.styleSceneValidator = styleSceneValidator;
        this.aiModelRepository = aiModelRepository;
        this.upstreamEndpointRepository = upstreamEndpointRepository;
        this.scriptConfigRepository = scriptConfigRepository;
        this.scriptLlmClient = scriptLlmClient;
        this.styleTemplateRepository = styleTemplateRepository;
    }

    @Transactional
    public AdminPhongcachConfigResponse getConfig() {
        MarketingFeatureConfig cfg = configService.getOrCreateConfig();
        return mapToConfigResponse(cfg);
    }

    @Transactional
    public AdminPhongcachConfigResponse updateConfig(AdminPhongcachConfigRequest req) {
        String requestedModelId = req.getModelId() != null ? req.getModelId().trim() : "";
        AiModel existingModel = aiModelRepository.findById(requestedModelId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Model '" + requestedModelId + "' không tồn tại trong danh mục AI Models. Vui lòng tạo/chọn model tại AI Models hoặc AI Gateway trước."));

        MarketingFeatureConfig saved = (req.getScriptCost() != null)
                ? configService.updatePhongcachConfig(
                        existingModel.getId(),
                        req.getCostCredits(),
                        req.getScriptCost(),
                        req.getTemperature(),
                        req.getMaxTokens(),
                        req.getTimeoutMs(),
                        req.getSystemPromptExtra(),
                        req.getIsActive()
                )
                : configService.updatePhongcachConfig(
                        existingModel.getId(),
                        req.getCostCredits(),
                        req.getTemperature(),
                        req.getMaxTokens(),
                        req.getTimeoutMs(),
                        req.getSystemPromptExtra(),
                        req.getIsActive()
                );
        return mapToConfigResponse(saved);
    }

    public AdminPhongcachTestResponse testConfig(AdminPhongcachTestRequest req) {
        MarketingFeatureConfig cfg = configService.getOrCreateConfig();
        String configuredModelId = cfg.getPhongcachModelId() != null ? cfg.getPhongcachModelId().trim() : "";
        String fallbackModelId = configuredModelId.isBlank()
                ? scriptConfigRepository.findByConfigKey(ScriptConfig.DEFAULT_KEY)
                        .map(ScriptConfig::getModelId)
                        .orElse("")
                : configuredModelId;

        if (fallbackModelId.isBlank()) {
            throw new IllegalStateException("Chưa chọn AI Model cho Video Phong Cách. Vui lòng chọn một Model từ AI Models & Gateway.");
        }

        ScriptConfig llmCfg = ScriptConfig.builder()
                .configKey("PHONGCACH_TEST")
                .modelId(fallbackModelId)
                .temperature(cfg.getPhongcachTemperature() != null ? cfg.getPhongcachTemperature() : 0.75)
                .maxTokens(cfg.getPhongcachMaxTokens() != null ? cfg.getPhongcachMaxTokens() : 8192)
                .timeoutMs(cfg.getPhongcachTimeoutMs() != null ? cfg.getPhongcachTimeoutMs() : 120000)
                .isActive(true)
                .build();

        int dur = req != null && req.getDuration() != null && req.getDuration() > 0 ? req.getDuration() : 8;
        String tplId = req != null && req.getTemplateId() != null && !req.getTemplateId().isBlank()
                ? req.getTemplateId().trim() : "001";
        StyleTemplate tpl = styleTemplateRepository != null
                ? styleTemplateRepository.findByStyleCode(tplId).orElse(null)
                : null;
        String tplName = req != null && req.getTemplateName() != null && !req.getTemplateName().isBlank()
                ? req.getTemplateName().trim()
                : (tpl != null ? tpl.getName() : "Phong cách #" + tplId);
        String sampleContent = req != null && req.getContent() != null && !req.getContent().isBlank()
                ? req.getContent().trim()
                : "Hố đen giả định: Điều gì xảy ra nếu một hố đen nhỏ xuất hiện gần Trái Đất trong 8 giây?";

        String extra = cfg.getPhongcachSystemPromptExtra();
        if (tpl != null && tpl.getSystemPrompt() != null && !tpl.getSystemPrompt().isBlank()) {
            extra = tpl.getSystemPrompt() + (extra != null && !extra.isBlank() ? "\n\n" + extra : "");
        }

        String sysPrompt = PhongcachService.buildSceneWriterSystemPrompt(dur, extra);
        String userPrompt = "Style #" + tplId + ": " + tplName
                + "\nTarget duration: " + dur + " seconds (1080x1920 vertical 9:16)."
                + "\n\nUser Vietnamese Content to animate:\n" + sampleContent;

        long startMs = System.currentTimeMillis();
        ScriptLlmClient.RawCompletionResult raw = scriptLlmClient.generateRawCompletion(
                llmCfg, sysPrompt, userPrompt, sampleContent, "vi", false);
        long elapsedMs = Math.max(1L, System.currentTimeMillis() - startMs);

        String candidateHtml = styleSceneValidator.stripCodeFencesAndEnsureRuntime(raw.text(), dur);
        StyleSceneValidator.ValidationResult check = styleSceneValidator.validate(candidateHtml);
        AiModel model = aiModelRepository.findById(fallbackModelId).orElse(null);

        return AdminPhongcachTestResponse.builder()
                .modelId(fallbackModelId)
                .provider(model != null ? model.getProvider() : null)
                .upstreamName(raw.upstreamName())
                .durationMs(elapsedMs)
                .charCount(candidateHtml.length())
                .valid(check.valid())
                .violations(check.violations())
                .htmlPreview(candidateHtml)
                .build();
    }

    // ==================== PER-STYLE SYSTEM PROMPT & CUSTOM STYLES CRUD ====================

    @Transactional(readOnly = true)
    public List<StyleTemplateDto> listAllStyles(String query, String category) {
        if (styleTemplateRepository == null) return List.of();
        String q = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
        String cat = category != null ? category.trim().toLowerCase(Locale.ROOT) : "";

        return styleTemplateRepository.findAllByOrderByDisplayOrderAscStyleCodeAsc().stream()
                .filter(s -> cat.isBlank() || cat.equalsIgnoreCase(s.getCategory()))
                .filter(s -> q.isBlank()
                        || (s.getStyleCode() != null && s.getStyleCode().toLowerCase(Locale.ROOT).contains(q))
                        || (s.getName() != null && s.getName().toLowerCase(Locale.ROOT).contains(q))
                        || (s.getGenre() != null && s.getGenre().toLowerCase(Locale.ROOT).contains(q))
                        || (s.getBlurb() != null && s.getBlurb().toLowerCase(Locale.ROOT).contains(q))
                        || (s.getSystemPrompt() != null && s.getSystemPrompt().toLowerCase(Locale.ROOT).contains(q)))
                .map(PhongcachService::toStyleDto)
                .toList();
    }

    @Transactional
    public StyleTemplateDto createStyle(SaveStyleTemplateRequest req) {
        String code = req.getStyleCode().trim();
        if (styleTemplateRepository.existsByStyleCode(code)) {
            throw new IllegalArgumentException("Mã phong cách '" + code + "' đã tồn tại. Vui lòng chọn mã khác.");
        }
        StyleTemplate entity = StyleTemplate.builder()
                .styleCode(code)
                .name(req.getName().trim())
                .nameEn(trimOrNull(req.getNameEn()))
                .blurb(trimOrNull(req.getBlurb()))
                .blurbEn(trimOrNull(req.getBlurbEn()))
                .category(req.getCategory().trim().toLowerCase(Locale.ROOT))
                .genre(trimOrNull(req.getGenre()))
                .genreEn(trimOrNull(req.getGenreEn()))
                .techniquesJson(toJson(req.getTechniques()))
                .thumbnailUrl(trimOrNull(req.getThumbnailUrl()))
                .systemPrompt(trimOrNull(req.getSystemPrompt()))
                .isBuiltin(false)
                .isActive(req.getIsActive() == null || req.getIsActive())
                .displayOrder(req.getDisplayOrder() != null ? req.getDisplayOrder() : 1000)
                .build();
        return PhongcachService.toStyleDto(styleTemplateRepository.save(entity));
    }

    @Transactional
    public StyleTemplateDto updateStyle(String styleCode, SaveStyleTemplateRequest req) {
        StyleTemplate entity = styleTemplateRepository.findByStyleCode(styleCode.trim())
                .orElseThrow(() -> new ResourceNotFoundException("StyleTemplate", "styleCode", styleCode));

        entity.setName(req.getName().trim());
        entity.setNameEn(trimOrNull(req.getNameEn()));
        entity.setBlurb(trimOrNull(req.getBlurb()));
        entity.setBlurbEn(trimOrNull(req.getBlurbEn()));
        entity.setCategory(req.getCategory().trim().toLowerCase(Locale.ROOT));
        entity.setGenre(trimOrNull(req.getGenre()));
        entity.setGenreEn(trimOrNull(req.getGenreEn()));
        if (req.getTechniques() != null) {
            entity.setTechniquesJson(toJson(req.getTechniques()));
        }
        entity.setThumbnailUrl(trimOrNull(req.getThumbnailUrl()));
        entity.setSystemPrompt(trimOrNull(req.getSystemPrompt()));
        if (req.getIsActive() != null) {
            entity.setIsActive(req.getIsActive());
        }
        if (req.getDisplayOrder() != null) {
            entity.setDisplayOrder(req.getDisplayOrder());
        }
        return PhongcachService.toStyleDto(styleTemplateRepository.save(entity));
    }

    @Transactional
    public void deleteStyle(String styleCode) {
        StyleTemplate entity = styleTemplateRepository.findByStyleCode(styleCode.trim())
                .orElseThrow(() -> new ResourceNotFoundException("StyleTemplate", "styleCode", styleCode));
        if (Boolean.TRUE.equals(entity.getIsBuiltin())) {
            throw new IllegalArgumentException("Không thể xóa phong cách mặc định hệ thống — hãy chuyển sang Tắt hiển thị.");
        }
        styleTemplateRepository.delete(entity);
    }

    @Transactional
    public StyleTemplateDto resetBuiltinPrompt(String styleCode) {
        StyleTemplate entity = styleTemplateRepository.findByStyleCode(styleCode.trim())
                .orElseThrow(() -> new ResourceNotFoundException("StyleTemplate", "styleCode", styleCode));
        StyleTemplateSeeder.SeedEntry seed = StyleTemplateSeeder.findSeedByCode(entity.getStyleCode());
        if (seed == null) {
            throw new IllegalArgumentException("Phong cách này là tùy chỉnh, không có prompt mặc định gốc.");
        }
        entity.setSystemPrompt(seed.systemPrompt());
        return PhongcachService.toStyleDto(styleTemplateRepository.save(entity));
    }

    // ==================== RUNS MONITOR ====================

    @Transactional(readOnly = true)
    public AdminPhongcachRunsPage listRuns(String query, String status, int page, int size) {
        Page<WorkspaceRun> resultPage = workspaceRunService.searchAdminRuns(
                query,
                null,
                PHONGCACH_KINDS,
                status,
                page,
                size
        );

        List<AdminPhongcachRunItem> items = resultPage.getContent().stream()
                .map(this::mapRunItem)
                .toList();

        long running = workspaceRunService.countByKindsAndStatus(PHONGCACH_KINDS, "RUNNING")
                + workspaceRunService.countByKindsAndStatus(PHONGCACH_KINDS, "QUEUED");

        return AdminPhongcachRunsPage.builder()
                .items(items)
                .totalItems(resultPage.getTotalElements())
                .totalPages(resultPage.getTotalPages())
                .page(resultPage.getNumber())
                .size(resultPage.getSize())
                .totalRuns(workspaceRunService.countByKinds(PHONGCACH_KINDS))
                .runningCount(running)
                .doneCount(workspaceRunService.countByKindsAndStatus(PHONGCACH_KINDS, "DONE"))
                .failedCount(workspaceRunService.countByKindsAndStatus(PHONGCACH_KINDS, "FAILED"))
                .cancelledCount(workspaceRunService.countByKindsAndStatus(PHONGCACH_KINDS, "CANCELLED"))
                .build();
    }

    public WorkspaceRunDto cancelRun(String runUuid) {
        return workspaceRunService.cancelRunByAdmin(runUuid);
    }

    private AdminPhongcachConfigResponse mapToConfigResponse(MarketingFeatureConfig cfg) {
        String explicitModelId = cfg.getPhongcachModelId() != null ? cfg.getPhongcachModelId().trim() : "";
        boolean inherited = explicitModelId.isBlank();
        String effectiveModelId = inherited
                ? scriptConfigRepository.findByConfigKey(ScriptConfig.DEFAULT_KEY)
                        .map(ScriptConfig::getModelId)
                        .orElse("")
                : explicitModelId;

        AiModel model = !effectiveModelId.isBlank()
                ? aiModelRepository.findById(effectiveModelId).orElse(null)
                : null;
        AiCapability cap = model != null ? scriptLlmClient.resolveCapabilityForScript(model) : null;
        AiDispatchGroup dg = cap != null ? cap.getDispatchGroup() : null;
        int activeUpstreams = dg != null
                ? upstreamEndpointRepository.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(dg.getId()).size()
                : 0;

        return AdminPhongcachConfigResponse.builder()
                .modelId(effectiveModelId)
                .modelName(model != null ? model.getName() : null)
                .provider(model != null ? model.getProvider() : null)
                .serviceType(model != null ? model.getServiceType() : null)
                .dispatchGroupId(dg != null ? dg.getId() : null)
                .dispatchGroupCode(dg != null ? dg.getGroupCode() : null)
                .dispatchGroupName(dg != null ? dg.getName() : null)
                .activeUpstreamsCount(activeUpstreams)
                .modelExists(model != null)
                .modelActive(model != null && Boolean.TRUE.equals(model.getIsActive()))
                .modelMaintenance(model != null && Boolean.TRUE.equals(model.getIsMaintenance()))
                .inheritedFromScripts(inherited)
                .costCredits(cfg.getPhongcachSceneCost() != null ? cfg.getPhongcachSceneCost() : new BigDecimal("50.00"))
                .scriptCost(cfg.getPhongcachScriptCost() != null ? cfg.getPhongcachScriptCost() : BigDecimal.ZERO)
                .temperature(cfg.getPhongcachTemperature() != null ? cfg.getPhongcachTemperature() : 0.75)
                .maxTokens(cfg.getPhongcachMaxTokens() != null ? cfg.getPhongcachMaxTokens() : 8192)
                .timeoutMs(cfg.getPhongcachTimeoutMs() != null ? cfg.getPhongcachTimeoutMs() : 120000)
                .systemPromptExtra(cfg.getPhongcachSystemPromptExtra() != null ? cfg.getPhongcachSystemPromptExtra() : "")
                .isActive(!Boolean.FALSE.equals(cfg.getPhongcachIsActive()))
                .updatedAt(cfg.getUpdatedAt())
                .build();
    }

    private AdminPhongcachRunItem mapRunItem(WorkspaceRun run) {
        String inputSummary = extractInputSummary(run.getInputJson());
        String resultTitle = extractResultTitle(run.getResultJson());
        int htmlLength = run.getStreamText() != null ? run.getStreamText().length() : 0;

        return AdminPhongcachRunItem.builder()
                .runUuid(run.getRunUuid())
                .userEmail(run.getUser() != null ? run.getUser().getEmail() : "")
                .kind(run.getKind())
                .status(run.getStatus())
                .stage(run.getStage())
                .costCredits(run.getCostCredits())
                .refunded(run.getRefunded())
                .errorMessage(run.getErrorMessage())
                .htmlLength(htmlLength)
                .streamText(run.getStreamText())
                .inputSummary(inputSummary)
                .resultTitle(resultTitle)
                .createdAt(run.getCreatedAt())
                .finishedAt(run.getFinishedAt())
                .build();
    }

    private static String extractInputSummary(String inputJson) {
        if (inputJson == null || inputJson.isBlank()) return "";
        try {
            JsonNode n = MAPPER.readTree(inputJson);
            String tpl = n.path("templateId").asText("");
            String tplName = n.path("templateName").asText("");
            String content = n.path("content").asText(n.path("topic").asText(""));
            String sceneUuid = n.path("sceneUuid").asText("");
            if (!content.isBlank()) {
                String prefix = !tpl.isBlank() ? "#" + tpl + (tplName.isBlank() ? "" : " " + tplName) + " · " : "";
                String combined = prefix + content.replaceAll("\\s+", " ").trim();
                return combined.length() > 140 ? combined.substring(0, 137) + "..." : combined;
            }
            if (!sceneUuid.isBlank()) {
                return "Repair " + sceneUuid + ": " + n.path("error").asText("");
            }
        } catch (Exception ignored) {
        }
        return inputJson.length() > 140 ? inputJson.substring(0, 137) + "..." : inputJson;
    }

    private static String extractResultTitle(String resultJson) {
        if (resultJson == null || resultJson.isBlank()) return null;
        try {
            JsonNode n = MAPPER.readTree(resultJson);
            String title = n.path("title").asText("");
            return title.isBlank() ? null : title;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String toJson(List<String> list) {
        if (list == null) return "[]";
        try {
            return MAPPER.writeValueAsString(list);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private static String trimOrNull(String v) {
        return v != null && !v.isBlank() ? v.trim() : null;
    }
}
