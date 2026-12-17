package com.example.myapp.features.marketing;

import com.example.myapp.features.gateway.AiCapability;
import com.example.myapp.features.gateway.AiDispatchGroup;
import com.example.myapp.features.gateway.AiModel;
import com.example.myapp.features.gateway.AiModelRepository;
import com.example.myapp.features.gateway.AiUpstreamEndpointRepository;
import com.example.myapp.features.marketing.dto.AdminPhongcachDtos.*;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.features.script.ScriptConfig;
import com.example.myapp.features.script.ScriptConfigRepository;
import com.example.myapp.features.script.ScriptLlmClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AdminPhongcachService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final List<String> PHONGCACH_KINDS = List.of("scene_write", "scene_repair");

    private final MarketingConfigService configService;
    private final WorkspaceRunService workspaceRunService;
    private final StyleSceneValidator styleSceneValidator;
    private final AiModelRepository aiModelRepository;
    private final AiUpstreamEndpointRepository upstreamEndpointRepository;
    private final ScriptConfigRepository scriptConfigRepository;
    private final ScriptLlmClient scriptLlmClient;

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

        MarketingFeatureConfig saved = configService.updatePhongcachConfig(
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
                ? req.getTemplateId().trim() : "034";
        String tplName = req != null && req.getTemplateName() != null && !req.getTemplateName().isBlank()
                ? req.getTemplateName().trim() : "Phong cách #" + tplId;
        String sampleContent = req != null && req.getContent() != null && !req.getContent().isBlank()
                ? req.getContent().trim()
                : "Hố đen giả định: Điều gì xảy ra nếu một hố đen nhỏ xuất hiện gần Trái Đất trong 8 giây?";

        String sysPrompt = PhongcachService.buildSceneWriterSystemPrompt(dur, cfg.getPhongcachSystemPromptExtra());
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
            String content = n.path("content").asText("");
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
}
