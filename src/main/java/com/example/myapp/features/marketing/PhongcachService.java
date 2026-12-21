package com.example.myapp.features.marketing;

import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.marketing.dto.CreateStyleSceneRequest;
import com.example.myapp.features.marketing.dto.PhongcachActionDtos.*;
import com.example.myapp.features.marketing.dto.StyleSceneDto;
import com.example.myapp.features.marketing.dto.StyleSceneDto.StyleSceneSegmentDto;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.features.script.ScriptLlmClient;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;

@Service
@Slf4j
public class PhongcachService {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private final MarketingConfigService configService;
    private final WorkspaceRunService workspaceRunService;
    private final MarketingLlmHelper llmHelper;
    private final StyleSceneValidator validator;
    private final StyleSceneRepository styleSceneRepository;
    private final StyleScenePersistenceHelper persistenceHelper;
    private final StyleTemplateRepository styleTemplateRepository;

    private final ExecutorService segmentExecutor = Executors.newFixedThreadPool(4);

    public PhongcachService(
            MarketingConfigService configService,
            WorkspaceRunService workspaceRunService,
            MarketingLlmHelper llmHelper,
            StyleSceneValidator validator,
            StyleSceneRepository styleSceneRepository,
            StyleScenePersistenceHelper persistenceHelper
    ) {
        this(configService, workspaceRunService, llmHelper, validator,
                styleSceneRepository, persistenceHelper, null);
    }

    @Autowired
    public PhongcachService(
            MarketingConfigService configService,
            WorkspaceRunService workspaceRunService,
            MarketingLlmHelper llmHelper,
            StyleSceneValidator validator,
            StyleSceneRepository styleSceneRepository,
            StyleScenePersistenceHelper persistenceHelper,
            StyleTemplateRepository styleTemplateRepository
    ) {
        this.configService = configService;
        this.workspaceRunService = workspaceRunService;
        this.llmHelper = llmHelper;
        this.validator = validator;
        this.styleSceneRepository = styleSceneRepository;
        this.persistenceHelper = persistenceHelper;
        this.styleTemplateRepository = styleTemplateRepository;
    }

    @PreDestroy
    public void shutdown() {
        segmentExecutor.shutdownNow();
    }

    @Transactional(readOnly = true)
    public List<StyleTemplateDto> listPublicStyles() {
        if (styleTemplateRepository == null) {
            return Collections.emptyList();
        }
        return styleTemplateRepository.findByIsActiveTrueOrderByDisplayOrderAscStyleCodeAsc()
                .stream()
                .map(PhongcachService::toStyleDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<StyleSceneDto> listScenes(User user) {
        return styleSceneRepository.findByUserIdOrderByCreatedAtDesc(user.getId(), PageRequest.of(0, 40))
                .stream()
                .map(PhongcachService::toDto)
                .toList();
    }

    private static final List<String> VIDEO_QUEUE_RUN_KINDS = List.of(
            "scene_write", "scene_segment_edit", "scene_repair"
    );

    @Transactional(readOnly = true)
    public List<StyleSceneDto> getQueue(User user, int limit) {
        int safeLimit = Math.max(1, Math.min(50, limit));
        return styleSceneRepository.findByUserIdOrderByCreatedAtDesc(user.getId(), PageRequest.of(0, safeLimit))
                .stream()
                .map(PhongcachService::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public PhongcachQueueStateDto getLiveQueue(User user, int limit) {
        int safeLimit = Math.max(1, Math.min(50, limit));
        List<WorkspaceRunDto> recentRuns = workspaceRunService.listQueueByKinds(user, VIDEO_QUEUE_RUN_KINDS, safeLimit);
        List<StyleSceneDto> scenes = getQueue(user, safeLimit);
        int runningCount = (int) recentRuns.stream()
                .filter(r -> "RUNNING".equalsIgnoreCase(r.getStatus()) || "QUEUED".equalsIgnoreCase(r.getStatus()))
                .count();
        return PhongcachQueueStateDto.builder()
                .activeRuns(recentRuns)
                .scenes(scenes)
                .runningCount(runningCount)
                .build();
    }

    @Transactional(readOnly = true)
    public StyleSceneDto getScene(User user, String sceneUuid) {
        StyleScene entity = styleSceneRepository.findBySceneUuidAndUserId(sceneUuid, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("StyleScene", "sceneUuid", sceneUuid));
        return toDto(entity);
    }

    public WorkspaceRunDto planScriptRun(User user, ScriptPlanRequest request) {
        MarketingFeatureConfig cfg = configService.getOrCreateConfig();
        ensurePhongcachActive(cfg);

        String templateId = request.getTemplateId().trim();
        StyleTemplate tpl = findStyleIfRepoAvailable(templateId);
        ensureStyleActive(tpl);

        String templateName = resolveStyleName(tpl, request.getTemplateName(), templateId);
        String stylePrompt = resolveCombinedStylePrompt(tpl, request.getTemplateBlurb(),
                request.getTemplateGenre(), request.getTemplateTechniques(), cfg.getPhongcachSystemPromptExtra());

        int targetDur = request.getTargetDuration() != null
                ? Math.max(5, Math.min(120, request.getTargetDuration()))
                : 30;
        int suggestedBeats = request.getSegmentCountHint() != null && request.getSegmentCountHint() >= 2
                ? Math.min(12, request.getSegmentCountHint())
                : Math.max(3, Math.min(8, (int) Math.round(targetDur / 7.5)));

        BigDecimal cost = cfg.getPhongcachScriptCost() != null ? cfg.getPhongcachScriptCost() : BigDecimal.ZERO;
        String cleanTopic = request.getTopic().trim();

        return workspaceRunService.startAsyncRun(user, "scene_script_plan", "spl", cost, request, progress -> {
            progress.updateStage("writing", null);
            String sysPrompt = """
                    Bạn là Đạo diễn Kịch bản Motion Graphics & Video Faceless theo từng phân đoạn thời lượng chính xác.
                    Phong cách đang sử dụng: #%s · %s
                    %s

                    Hãy chia ý tưởng người dùng thành %d phân đoạn nối tiếp liên tục từ 0:00 đến %s (tổng đúng %d giây).
                    Trả về DUY NHẤT một JSON object hợp lệ (không bọc ```):
                    {
                      "title": "Tiêu đề ngắn gọn của video",
                      "segments": [
                        {
                          "index": 1,
                          "startSec": 0,
                          "endSec": 5,
                          "timeRange": "0:00 - 0:05",
                          "visualPrompt": "Mô tả chi tiết hình ảnh, hiệu ứng shader/3D, thẻ đồng hồ/HUD và chuyển động camera cho đúng đoạn thời gian này",
                          "voiceoverText": "Lời thoại (Voiceover) tiếng Việt tự nhiên khớp với đoạn thời gian này"
                        }
                      ]
                    }
                    QUY TẮC BẮT BUỘC:
                    - Các đoạn phải nối tiếp khít nhau: startSec đoạn 1 = 0, startSec đoạn sau = endSec đoạn trước, endSec đoạn cuối = %d.
                    - Mỗi đoạn tối thiểu 2 giây. Mô tả hình ảnh phải khai thác đúng chất liệu & kỹ thuật của Phong cách đã chọn.
                    """.formatted(
                    templateId,
                    templateName,
                    stylePrompt.isBlank() ? "" : "\nHướng dẫn riêng của phong cách:\n" + stylePrompt,
                    suggestedBeats,
                    formatMmSs(targetDur),
                    targetDur,
                    targetDur
            );

            String userMsg = "Ý tưởng video của người dùng (tổng thời lượng " + targetDur + " giây):\n" + cleanTopic;
            ScriptLlmClient.RawCompletionResult raw = llmHelper.complete(sysPrompt, userMsg, cleanTopic, "vi", 3072);
            progress.updateStage("checking", raw.text());

            JsonNode root = llmHelper.parseJsonResult(raw.text());
            List<ScriptPlanSegmentDto> parsedSegments = normalizePlannedSegments(root, cleanTopic, targetDur, suggestedBeats);
            String title = root != null && !root.path("title").asText("").isBlank()
                    ? root.path("title").asText("").trim()
                    : buildShortTitle(cleanTopic, templateName);

            return ScriptPlanResponse.builder()
                    .title(title)
                    .templateId(templateId)
                    .totalDuration(targetDur)
                    .segments(parsedSegments)
                    .build();
        });
    }

    public WorkspaceRunDto createSceneRun(User user, CreateStyleSceneRequest request) {
        MarketingFeatureConfig cfg = configService.getOrCreateConfig();
        ensurePhongcachActive(cfg);
        BigDecimal cost = cfg.getPhongcachSceneCost() != null ? cfg.getPhongcachSceneCost() : new BigDecimal("50.00");

        String templateId = request.getTemplateId().trim();
        StyleTemplate tpl = findStyleIfRepoAvailable(templateId);
        ensureStyleActive(tpl);

        String templateName = resolveStyleName(tpl, request.getTemplateName(), templateId);
        String blurb = tpl != null && tpl.getBlurb() != null ? tpl.getBlurb() : request.getTemplateBlurb();
        String genre = tpl != null && tpl.getGenre() != null ? tpl.getGenre() : request.getTemplateGenre();
        List<String> techniques = tpl != null ? parseStringList(tpl.getTechniquesJson()) : request.getTemplateTechniques();
        String customStylePrompt = resolveCombinedStylePrompt(tpl, blurb, genre, techniques, cfg.getPhongcachSystemPromptExtra());

        String cleanContent = request.getContent().trim();
        List<CreateStyleSceneRequest.SceneSegmentInput> rawSegs = request.getSegments();

        if (rawSegs != null && !rawSegs.isEmpty()) {
            List<StyleSceneSegmentDto> normalizedSegs = normalizeIncomingSegments(rawSegs);
            int totalDur = Math.max(3, normalizedSegs.get(normalizedSegs.size() - 1).getEndSec());
            final String globalExtra = cfg.getPhongcachSystemPromptExtra();
            final String combinedStylePrompt = customStylePrompt;

            return workspaceRunService.startAsyncRun(user, "scene_write", "scn", cost, request, progress -> {
                progress.updateStage("writing", null);
                List<StyleSceneSegmentDto> renderedSegs = generateSegmentsConcurrently(
                        normalizedSegs,
                        templateId,
                        templateName,
                        techniques,
                        combinedStylePrompt,
                        globalExtra,
                        cleanContent,
                        null,
                        progress
                );

                progress.updateStage("saving", renderedSegs.get(0).getHtmlCode());
                String title = buildShortTitle(cleanContent, templateName);
                String segJson = writeSegmentsJson(renderedSegs);
                String voiceCfgJson = writeVoiceConfigJson(request.getVoiceConfig());
                boolean subEnabled = resolveSubtitleEnabled(request.getSubtitleEnabled(), request.getSubtitleConfig());
                String subCfgJson = writeSubtitleConfigJson(normalizeSubtitleConfig(subEnabled, request.getSubtitleConfig()));
                StyleScene saved = persistenceHelper.saveNewScene(
                        user.getId(),
                        templateId,
                        templateName,
                        title,
                        cleanContent,
                        cleanContent,
                        totalDur,
                        Boolean.TRUE.equals(request.getMusic()),
                        Boolean.TRUE.equals(request.getSfx()),
                        request.getMusicTrackId(),
                        renderedSegs.get(0).getHtmlCode(),
                        segJson,
                        Boolean.TRUE.equals(request.getVoiceEnabled()),
                        voiceCfgJson,
                        trimToNull(request.getVoiceAudioUrl()),
                        subEnabled,
                        subCfgJson
                );
                return toDto(saved);
            });
        }

        int duration = request.getDuration() != null ? request.getDuration() : 8;
        final String extraPrompt = customStylePrompt;

        return workspaceRunService.startAsyncRun(user, "scene_write", "scn", cost, request, progress -> {
            progress.updateStage("writing", null);
            String sysPrompt = buildSceneWriterSystemPrompt(duration, extraPrompt, techniques);
            String userPrompt = buildSceneWriterUserPrompt(templateId, templateName, blurb,
                    genre, techniques, cleanContent, duration);

            String candidateHtml = generateAndValidateHtml(sysPrompt, userPrompt, cleanContent, duration, progress);
            progress.updateStage("saving", candidateHtml);
            String title = buildShortTitle(cleanContent, templateName);
            String voiceCfgJson = writeVoiceConfigJson(request.getVoiceConfig());
            boolean subEnabled = resolveSubtitleEnabled(request.getSubtitleEnabled(), request.getSubtitleConfig());
            String subCfgJson = writeSubtitleConfigJson(normalizeSubtitleConfig(subEnabled, request.getSubtitleConfig()));
            StyleScene saved = persistenceHelper.saveNewScene(
                    user.getId(),
                    templateId,
                    templateName,
                    title,
                    cleanContent,
                    cleanContent,
                    duration,
                    Boolean.TRUE.equals(request.getMusic()),
                    Boolean.TRUE.equals(request.getSfx()),
                    request.getMusicTrackId(),
                    candidateHtml,
                    null,
                    Boolean.TRUE.equals(request.getVoiceEnabled()),
                    voiceCfgJson,
                    trimToNull(request.getVoiceAudioUrl()),
                    subEnabled,
                    subCfgJson
            );
            return toDto(saved);
        });
    }

    public WorkspaceRunDto editSceneSegmentsRun(
            User user,
            String sceneUuid,
            EditStyleSceneSegmentsRequest request
    ) {
        MarketingFeatureConfig cfg = configService.getOrCreateConfig();
        ensurePhongcachActive(cfg);

        StyleScene existing = styleSceneRepository.findBySceneUuidAndUserId(sceneUuid, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("StyleScene", "sceneUuid", sceneUuid));

        List<StyleSceneSegmentDto> currentSegs = readSegmentsJson(existing.getScriptSegmentsJson());
        if (currentSegs.isEmpty()) {
            throw new IllegalArgumentException("Video này chưa có kịch bản phân đoạn theo Thời lượng để chỉnh sửa từng phần.");
        }

        Map<String, SegmentEditItem> editMap = new LinkedHashMap<>();
        for (SegmentEditItem item : request.getEdits()) {
            String key = item.getSegmentId() != null ? item.getSegmentId().trim() : "";
            if (!key.isBlank()) {
                editMap.put(key, item);
            }
        }
        List<StyleSceneSegmentDto> targets = currentSegs.stream()
                .filter(s -> editMap.containsKey(s.getSegmentId()))
                .toList();
        if (targets.isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy phân đoạn Thời lượng khớp để chỉnh sửa.");
        }

        BigDecimal baseCost = cfg.getPhongcachSceneCost() != null ? cfg.getPhongcachSceneCost() : new BigDecimal("50.00");
        BigDecimal editCost = calculateProportionalSegmentEditCost(baseCost, currentSegs.size(), targets.size());

        StyleTemplate tpl = findStyleIfRepoAvailable(existing.getTemplateId());
        String templateName = resolveStyleName(tpl, existing.getTemplateName(), existing.getTemplateId());
        List<String> techniques = tpl != null ? parseStringList(tpl.getTechniquesJson()) : null;
        String combinedStylePrompt = resolveCombinedStylePrompt(
                tpl,
                tpl != null ? tpl.getBlurb() : null,
                tpl != null ? tpl.getGenre() : null,
                techniques,
                cfg.getPhongcachSystemPromptExtra()
        );
        final String globalExtra = cfg.getPhongcachSystemPromptExtra();

        Map<Integer, StyleSceneSegmentDto> prevAllByIdx = new HashMap<>();
        for (StyleSceneSegmentDto seg : currentSegs) {
            if (seg.getIndex() != null) prevAllByIdx.put(seg.getIndex(), seg);
        }

        List<StyleSceneSegmentDto> updatedInputs = new ArrayList<>();
        Map<String, String> instructionsBySegId = new HashMap<>();
        for (StyleSceneSegmentDto seg : targets) {
            SegmentEditItem patch = editMap.get(seg.getSegmentId());
            updatedInputs.add(StyleSceneSegmentDto.builder()
                    .segmentId(seg.getSegmentId())
                    .index(seg.getIndex())
                    .startSec(seg.getStartSec())
                    .endSec(seg.getEndSec())
                    .timeRange(seg.getTimeRange())
                    .visualPrompt(patch.getVisualPrompt().trim())
                    .voiceoverText(patch.getVoiceoverText() != null ? patch.getVoiceoverText().trim() : seg.getVoiceoverText())
                    .voiceAudioUrl(patch.getVoiceAudioUrl() != null ? trimToNull(patch.getVoiceAudioUrl()) : seg.getVoiceAudioUrl())
                    .voiceDurationSec(patch.getVoiceDurationSec() != null ? patch.getVoiceDurationSec() : seg.getVoiceDurationSec())
                    .srtContent(patch.getSrtContent() != null ? patch.getSrtContent() : seg.getSrtContent())
                    .htmlCode(seg.getHtmlCode())
                    .build());
            if (patch.getInstruction() != null && !patch.getInstruction().isBlank()) {
                instructionsBySegId.put(seg.getSegmentId(), patch.getInstruction().trim());
            }
        }

        return workspaceRunService.startAsyncRun(user, "scene_segment_edit", "sedit", editCost, request, progress -> {
            progress.updateStage("writing", null);
            List<StyleSceneSegmentDto> regenerated = generateSegmentsConcurrently(
                    updatedInputs,
                    existing.getTemplateId(),
                    templateName,
                    techniques,
                    combinedStylePrompt,
                    globalExtra,
                    existing.getContentText(),
                    instructionsBySegId,
                    progress,
                    prevAllByIdx
            );

            Map<String, StyleSceneSegmentDto> byId = new LinkedHashMap<>();
            for (StyleSceneSegmentDto seg : regenerated) {
                byId.put(seg.getSegmentId(), seg);
            }

            List<StyleSceneSegmentDto> merged = new ArrayList<>(currentSegs.size());
            for (StyleSceneSegmentDto orig : currentSegs) {
                merged.add(byId.getOrDefault(orig.getSegmentId(), orig));
            }

            progress.updateStage("saving", merged.get(0).getHtmlCode());
            String segJson = writeSegmentsJson(merged);
            StyleScene saved = persistenceHelper.updateEditedSegments(
                    user.getId(),
                    sceneUuid,
                    segJson,
                    merged.get(0).getHtmlCode()
            );
            return toDto(saved);
        });
    }

    public static BigDecimal calculateProportionalSegmentEditCost(
            BigDecimal fullVideoCost,
            int totalSegments,
            int selectedSegments
    ) {
        if (fullVideoCost == null || fullVideoCost.compareTo(BigDecimal.ZERO) <= 0 || totalSegments <= 0 || selectedSegments <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (selectedSegments >= totalSegments) {
            return fullVideoCost.setScale(2, RoundingMode.HALF_UP);
        }
        return fullVideoCost
                .multiply(BigDecimal.valueOf(selectedSegments))
                .divide(BigDecimal.valueOf(totalSegments), 2, RoundingMode.HALF_UP);
    }

    public WorkspaceRunDto repairSceneRun(User user, String sceneUuid, String runtimeError) {
        MarketingFeatureConfig cfg = configService.getOrCreateConfig();
        ensurePhongcachActive(cfg);
        StyleScene existing = styleSceneRepository.findBySceneUuidAndUserId(sceneUuid, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("StyleScene", "sceneUuid", sceneUuid));

        if (existing.getRepairsLeft() == null || existing.getRepairsLeft() <= 0) {
            throw new IllegalArgumentException("Cảnh này đã hết lượt sửa lỗi miễn phí bằng AI.");
        }

        final String oldHtml = existing.getHtmlCode();
        final int duration = existing.getDurationSeconds() != null ? existing.getDurationSeconds() : 8;
        StyleTemplate repairTpl = findStyleIfRepoAvailable(existing.getTemplateId());
        final List<String> repairTechniques = repairTpl != null ? parseStringList(repairTpl.getTechniquesJson()) : null;
        final String extraPrompt = cfg.getPhongcachSystemPromptExtra();

        return workspaceRunService.startAsyncRun(user, "scene_repair", "rep", BigDecimal.ZERO,
                Map.of("sceneUuid", sceneUuid, "error", runtimeError != null ? runtimeError : ""),
                progress -> {
                    progress.updateStage("fixing", oldHtml);
                    String sysPrompt = buildSceneWriterSystemPrompt(duration, extraPrompt, repairTechniques);
                    String fixUser = "Cảnh HTML5 sau gặp lỗi runtime khi chạy trong trình duyệt:\nLỗi: "
                            + (runtimeError != null ? runtimeError : "Unknown runtime error")
                            + "\n\nHãy sửa lỗi triệt để và trả về DUY NHẤT file HTML hoàn chỉnh:\n\n" + oldHtml;
                    ScriptLlmClient.RawCompletionResult repaired = llmHelper.completePhongcach(sysPrompt, fixUser, runtimeError, "vi", 8192);
                    String nextHtml = validator.stripCodeFencesAndEnsureRuntime(repaired.text(), duration);
                    StyleSceneValidator.ValidationResult check = validator.validate(nextHtml);
                    if (!check.valid()) {
                        throw new IllegalStateException("Bản sửa chưa hợp lệ: " + String.join("; ", check.violations()));
                    }
                    progress.updateStage("saving", nextHtml);
                    StyleScene updated = persistenceHelper.updateRepairedScene(user.getId(), sceneUuid, nextHtml);
                    return toDto(updated);
                });
    }

    @Transactional
    public StyleSceneDto attachClipUrl(User user, String sceneUuid, String clipUrl) {
        StyleScene existing = styleSceneRepository.findBySceneUuidAndUserId(sceneUuid, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("StyleScene", "sceneUuid", sceneUuid));
        existing.setExportedClipUrl(clipUrl);
        return toDto(styleSceneRepository.save(existing));
    }

    @Transactional
    public StyleSceneDto updateSceneSubtitle(User user, String sceneUuid, UpdateStyleSceneSubtitleRequest req) {
        boolean subEnabled = resolveSubtitleEnabled(
                req != null ? req.getSubtitleEnabled() : null,
                req != null ? req.getSubtitleConfig() : null
        );
        StyleSceneDto.PhongcachSubtitleConfigDto normalized = normalizeSubtitleConfig(
                subEnabled,
                req != null ? req.getSubtitleConfig() : null
        );
        StyleScene saved = persistenceHelper.updateSceneSubtitle(
                user.getId(),
                sceneUuid,
                subEnabled,
                writeSubtitleConfigJson(normalized)
        );
        return toDto(saved);
    }

    private List<StyleSceneSegmentDto> generateSegmentsConcurrently(
            List<StyleSceneSegmentDto> segments,
            String templateId,
            String templateName,
            List<String> techniques,
            String combinedStylePrompt,
            String globalExtra,
            String overallTopic,
            Map<String, String> editInstructions,
            WorkspaceRunService.RunProgressUpdater progress
    ) throws Exception {
        Map<Integer, StyleSceneSegmentDto> allByIndex = new HashMap<>();
        for (StyleSceneSegmentDto s : segments) {
            if (s.getIndex() != null) allByIndex.put(s.getIndex(), s);
        }
        return generateSegmentsConcurrently(segments, templateId, templateName, techniques, combinedStylePrompt,
                globalExtra, overallTopic, editInstructions, progress, allByIndex);
    }

    private List<StyleSceneSegmentDto> generateSegmentsConcurrently(
            List<StyleSceneSegmentDto> targets,
            String templateId,
            String templateName,
            List<String> techniques,
            String combinedStylePrompt,
            String globalExtra,
            String overallTopic,
            Map<String, String> editInstructions,
            WorkspaceRunService.RunProgressUpdater progress,
            Map<Integer, StyleSceneSegmentDto> contextByIndex
    ) throws Exception {
        int totalContextCount = Math.max(targets.size(), contextByIndex.size());
        List<Future<StyleSceneSegmentDto>> futures = new ArrayList<>();

        for (StyleSceneSegmentDto seg : targets) {
            futures.add(segmentExecutor.submit(() -> {
                int segDur = Math.max(2, (seg.getEndSec() != null ? seg.getEndSec() : 5)
                        - (seg.getStartSec() != null ? seg.getStartSec() : 0));
                int idx = seg.getIndex() != null ? seg.getIndex() : 1;
                StyleSceneSegmentDto prevSeg = contextByIndex.get(idx - 1);
                StyleSceneSegmentDto nextSeg = contextByIndex.get(idx + 1);

                String segExtra = combinedStylePrompt != null && !combinedStylePrompt.isBlank()
                        ? combinedStylePrompt
                        : globalExtra;
                String sysPrompt = buildSceneWriterSystemPrompt(segDur, segExtra, techniques);

                StringBuilder up = new StringBuilder();
                up.append("Style #").append(templateId).append(": ").append(templateName).append("\n");
                up.append("Overall video topic: ").append(overallTopic != null ? overallTopic : "").append("\n");
                up.append("THIS SEGMENT: #").append(idx).append("/").append(totalContextCount)
                        .append(" · Time range: ").append(seg.getTimeRange())
                        .append(" (Local animation time t spans 0s to ").append(segDur).append("s).\n");
                up.append("Visual & Effects Direction for THIS range:\n").append(seg.getVisualPrompt()).append("\n\n");
                if (seg.getVoiceoverText() != null && !seg.getVoiceoverText().isBlank()) {
                    up.append("Narrative Voiceover context for pacing & mood (DO NOT draw bottom-third caption/subtitle bars inside the HTML DOM — Studio composites synchronized Voiceover subtitles separately over the video; focus strictly on visual artwork, shaders, watch/data cards, and focal titles described in Visual Direction):\n\"")
                            .append(seg.getVoiceoverText()).append("\"\n\n");
                }
                if (prevSeg != null) {
                    up.append("Continuity from previous segment (").append(prevSeg.getTimeRange()).append("): ")
                            .append(prevSeg.getVisualPrompt()).append("\n");
                }
                if (nextSeg != null) {
                    up.append("Continuity leading into next segment (").append(nextSeg.getTimeRange()).append("): ")
                            .append(nextSeg.getVisualPrompt()).append("\n");
                }
                String extraInstruction = editInstructions != null ? editInstructions.get(seg.getSegmentId()) : null;
                if (extraInstruction != null && !extraInstruction.isBlank()) {
                    up.append("\nUSER EDIT INSTRUCTION FOR THIS SEGMENT:\n").append(extraInstruction).append("\n");
                }
                if (seg.getHtmlCode() != null && !seg.getHtmlCode().isBlank()) {
                    up.append("\nKeep cohesive palette/font mood with the previous version while strictly applying the updated visual direction and user edits.");
                }

                String html = generateAndValidateHtml(sysPrompt, up.toString(),
                        seg.getVisualPrompt() + "\n" + (seg.getVoiceoverText() != null ? seg.getVoiceoverText() : ""),
                        segDur, null);

                return StyleSceneSegmentDto.builder()
                        .segmentId(seg.getSegmentId())
                        .index(seg.getIndex())
                        .startSec(seg.getStartSec())
                        .endSec(seg.getEndSec())
                        .timeRange(seg.getTimeRange())
                        .visualPrompt(seg.getVisualPrompt())
                        .voiceoverText(seg.getVoiceoverText())
                        .voiceAudioUrl(seg.getVoiceAudioUrl())
                        .voiceDurationSec(seg.getVoiceDurationSec())
                        .srtContent(seg.getSrtContent())
                        .htmlCode(html)
                        .updatedAt(LocalDateTime.now())
                        .build();
            }));
        }

        List<StyleSceneSegmentDto> results = new ArrayList<>(futures.size());
        try {
            for (int i = 0; i < futures.size(); i++) {
                StyleSceneSegmentDto doneSeg = futures.get(i).get();
                results.add(doneSeg);
                if (progress != null) {
                    progress.updateStage(i + 1 < futures.size() ? "writing" : "checking", doneSeg.getHtmlCode());
                }
            }
            return results;
        } catch (InterruptedException ie) {
            futures.forEach(f -> f.cancel(true));
            Thread.currentThread().interrupt();
            throw ie;
        } catch (ExecutionException ee) {
            futures.forEach(f -> f.cancel(true));
            if (ee.getCause() instanceof Exception ex) throw ex;
            throw new IllegalStateException(ee.getMessage(), ee);
        }
    }

    private String generateAndValidateHtml(
            String sysPrompt,
            String userPrompt,
            String contextText,
            int duration,
            WorkspaceRunService.RunProgressUpdater progress
    ) {
        ScriptLlmClient.RawCompletionResult raw = llmHelper.completePhongcach(
                sysPrompt, userPrompt, contextText, "vi", 8192);
        String candidateHtml = validator.stripCodeFencesAndEnsureRuntime(raw.text(), duration);
        if (progress != null) {
            progress.updateStage("checking", candidateHtml);
        }

        StyleSceneValidator.ValidationResult check = validator.validate(candidateHtml);
        if (!check.valid()) {
            if (progress != null) {
                progress.updateStage("fixing", candidateHtml);
            }
            String fixPrompt = "Mã HTML hiện tại vi phạm các lỗi sau:\n- "
                    + String.join("\n- ", check.violations())
                    + "\n\nHãy sửa lại toàn bộ file HTML hợp lệ (không giải thích, trả về nguyên file HTML hoàn chỉnh):\n"
                    + candidateHtml;
            ScriptLlmClient.RawCompletionResult repaired = llmHelper.completePhongcach(
                    sysPrompt, fixPrompt, contextText, "vi", 8192);
            candidateHtml = validator.stripCodeFencesAndEnsureRuntime(repaired.text(), duration);
            check = validator.validate(candidateHtml);
            if (!check.valid()) {
                throw new IllegalStateException("Scene HTML không đạt kiểm tra sandbox: " + String.join("; ", check.violations()));
            }
        }
        return candidateHtml;
    }

    private void ensurePhongcachActive(MarketingFeatureConfig cfg) {
        if (Boolean.FALSE.equals(cfg.getPhongcachIsActive())) {
            throw new IllegalArgumentException("Tính năng Video Phong Cách hiện đang tạm bảo trì bởi Quản trị viên.");
        }
    }

    private StyleTemplate findStyleIfRepoAvailable(String styleCode) {
        if (styleTemplateRepository == null || styleCode == null || styleCode.isBlank()) {
            return null;
        }
        return styleTemplateRepository.findByStyleCode(styleCode.trim()).orElse(null);
    }

    private void ensureStyleActive(StyleTemplate tpl) {
        if (tpl != null && Boolean.FALSE.equals(tpl.getIsActive())) {
            throw new IllegalArgumentException("Phong cách '" + tpl.getName() + "' hiện đang tạm ẩn bởi Quản trị viên.");
        }
    }

    private static String resolveStyleName(StyleTemplate tpl, String reqName, String fallbackCode) {
        if (tpl != null && tpl.getName() != null && !tpl.getName().isBlank()) return tpl.getName();
        if (reqName != null && !reqName.isBlank()) return reqName.trim();
        return "Phong cách #" + fallbackCode;
    }

    private static String resolveCombinedStylePrompt(
            StyleTemplate tpl,
            String reqBlurb,
            String reqGenre,
            List<String> reqTechniques,
            String globalExtra
    ) {
        StringBuilder sb = new StringBuilder();
        if (tpl != null && tpl.getSystemPrompt() != null && !tpl.getSystemPrompt().isBlank()) {
            sb.append("STYLE SYSTEM PROMPT:\n").append(tpl.getSystemPrompt().trim());
        } else {
            if (reqGenre != null && !reqGenre.isBlank()) sb.append("Genre: ").append(reqGenre).append("\n");
            if (reqTechniques != null && !reqTechniques.isEmpty()) sb.append("Techniques: ").append(String.join(", ", reqTechniques)).append("\n");
            if (reqBlurb != null && !reqBlurb.isBlank()) sb.append("Style direction: ").append(reqBlurb);
        }
        if (globalExtra != null && !globalExtra.isBlank()) {
            if (!sb.isEmpty()) sb.append("\n\n");
            sb.append(globalExtra.trim());
        }
        return sb.toString().trim();
    }

    static StyleSceneDto toDto(StyleScene s) {
        List<StyleSceneSegmentDto> segments = readSegmentsJson(s.getScriptSegmentsJson());
        return StyleSceneDto.builder()
                .sceneUuid(s.getSceneUuid())
                .templateId(s.getTemplateId())
                .templateName(s.getTemplateName())
                .title(s.getTitle())
                .contentText(s.getContentText())
                .scriptTopic(s.getScriptTopic())
                .durationSeconds(s.getDurationSeconds())
                .musicEnabled(s.getMusicEnabled())
                .sfxEnabled(s.getSfxEnabled())
                .musicTrackId(s.getMusicTrackId())
                .voiceEnabled(Boolean.TRUE.equals(s.getVoiceEnabled()))
                .voiceConfig(readVoiceConfigJson(s.getVoiceConfigJson()))
                .voiceAudioUrl(s.getVoiceAudioUrl())
                .subtitleEnabled(!Boolean.FALSE.equals(s.getSubtitleEnabled()))
                .subtitleConfig(readSubtitleConfigJson(s.getSubtitleConfigJson()))
                .htmlCode(s.getHtmlCode())
                .segments(segments)
                .editCount(s.getEditCount() != null ? s.getEditCount() : 0)
                .repairsLeft(s.getRepairsLeft())
                .exportedClipUrl(s.getExportedClipUrl())
                .status(s.getStatus())
                .createdAt(s.getCreatedAt())
                .build();
    }

    static StyleTemplateDto toStyleDto(StyleTemplate t) {
        return StyleTemplateDto.builder()
                .id(t.getStyleCode())
                .name(t.getName())
                .nameEn(t.getNameEn())
                .blurb(t.getBlurb())
                .blurbEn(t.getBlurbEn())
                .category(t.getCategory())
                .genre(t.getGenre())
                .genreEn(t.getGenreEn())
                .techniques(parseStringList(t.getTechniquesJson()))
                .thumbnail(t.getThumbnailUrl())
                .systemPrompt(t.getSystemPrompt())
                .isBuiltin(t.getIsBuiltin())
                .isActive(t.getIsActive())
                .displayOrder(t.getDisplayOrder())
                .updatedAt(t.getUpdatedAt())
                .build();
    }

    private static List<ScriptPlanSegmentDto> normalizePlannedSegments(
            JsonNode root,
            String topic,
            int totalDuration,
            int fallbackBeats
    ) {
        List<ScriptPlanSegmentDto> out = new ArrayList<>();
        if (root != null && root.path("segments").isArray()) {
            int cursor = 0;
            int idx = 1;
            for (JsonNode n : root.path("segments")) {
                int s = cursor;
                int rawEnd = n.path("endSec").asInt(0);
                int e = rawEnd > s ? rawEnd : Math.min(totalDuration, s + Math.max(2, totalDuration / Math.max(1, fallbackBeats)));
                if (idx == root.path("segments").size()) {
                    e = totalDuration;
                }
                if (s >= totalDuration) break;
                String vp = n.path("visualPrompt").asText("").trim();
                String vo = n.path("voiceoverText").asText("").trim();
                if (vp.isBlank()) vp = "Visual beat #" + idx + " highlighting: " + buildShortTitle(topic, "Scene");
                out.add(ScriptPlanSegmentDto.builder()
                        .segmentId("seg_" + idx)
                        .index(idx)
                        .startSec(s)
                        .endSec(Math.max(s + 1, e))
                        .timeRange(formatMmSs(s) + " - " + formatMmSs(Math.max(s + 1, e)))
                        .visualPrompt(vp)
                        .voiceoverText(vo)
                        .build());
                cursor = Math.max(s + 1, e);
                idx++;
            }
        }
        if (out.isEmpty()) {
            int step = Math.max(2, totalDuration / fallbackBeats);
            int cur = 0;
            for (int i = 1; i <= fallbackBeats && cur < totalDuration; i++) {
                int next = (i == fallbackBeats || cur + step >= totalDuration) ? totalDuration : cur + step;
                out.add(ScriptPlanSegmentDto.builder()
                        .segmentId("seg_" + i)
                        .index(i)
                        .startSec(cur)
                        .endSec(next)
                        .timeRange(formatMmSs(cur) + " - " + formatMmSs(next))
                        .visualPrompt("Phân đoạn #" + i + ": Minh họa trực quan " + buildShortTitle(topic, "chủ đề"))
                        .voiceoverText(i == 1 ? topic : "")
                        .build());
                cur = next;
            }
        }
        return out;
    }

    private static List<StyleSceneSegmentDto> normalizeIncomingSegments(List<CreateStyleSceneRequest.SceneSegmentInput> raw) {
        List<StyleSceneSegmentDto> out = new ArrayList<>();
        int cursor = 0;
        for (int i = 0; i < raw.size(); i++) {
            CreateStyleSceneRequest.SceneSegmentInput s = raw.get(i);
            int start = s.getStartSec() != null ? Math.max(cursor, s.getStartSec()) : cursor;
            int dur = (s.getEndSec() != null && s.getEndSec() > start) ? (s.getEndSec() - start) : 5;
            int end = start + Math.max(1, dur);
            String segId = (s.getSegmentId() != null && !s.getSegmentId().isBlank())
                    ? s.getSegmentId().trim()
                    : "seg_" + (i + 1);
            String vp = s.getVisualPrompt() != null ? s.getVisualPrompt().trim() : "";
            String vo = s.getVoiceoverText() != null ? s.getVoiceoverText().trim() : "";
            out.add(StyleSceneSegmentDto.builder()
                    .segmentId(segId)
                    .index(i + 1)
                    .startSec(start)
                    .endSec(end)
                    .timeRange(formatMmSs(start) + " - " + formatMmSs(end))
                    .visualPrompt(vp)
                    .voiceoverText(vo)
                    .voiceAudioUrl(trimToNull(s.getVoiceAudioUrl()))
                    .voiceDurationSec(s.getVoiceDurationSec())
                    .srtContent(trimToNull(s.getSrtContent()))
                    .build());
            cursor = end;
        }
        return out;
    }

    private static String trimToNull(String val) {
        if (val == null) return null;
        String t = val.trim();
        return t.isEmpty() ? null : t;
    }

    private static StyleSceneDto.PhongcachVoiceConfigDto readVoiceConfigJson(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return MAPPER.readValue(json, StyleSceneDto.PhongcachVoiceConfigDto.class);
        } catch (Exception ex) {
            return null;
        }
    }

    private static String writeVoiceConfigJson(StyleSceneDto.PhongcachVoiceConfigDto cfg) {
        if (cfg == null) return null;
        try {
            return MAPPER.writeValueAsString(cfg);
        } catch (Exception ex) {
            return null;
        }
    }

    private static boolean resolveSubtitleEnabled(
            Boolean explicitEnabled,
            StyleSceneDto.PhongcachSubtitleConfigDto cfg
    ) {
        if (explicitEnabled != null) return explicitEnabled;
        if (cfg != null && cfg.getEnabled() != null) return cfg.getEnabled();
        return true;
    }

    private static StyleSceneDto.PhongcachSubtitleConfigDto normalizeSubtitleConfig(
            boolean enabled,
            StyleSceneDto.PhongcachSubtitleConfigDto cfg
    ) {
        String mode = cfg != null && cfg.getMode() != null ? cfg.getMode().trim().toLowerCase(Locale.ROOT) : "karaoke";
        if (!"sentence".equals(mode) && !"none".equals(mode)) {
            mode = "karaoke";
        }
        String pos = cfg != null && cfg.getPosition() != null ? cfg.getPosition().trim().toLowerCase(Locale.ROOT) : "bottom";
        if (!"top".equals(pos) && !"middle".equals(pos)) {
            pos = "bottom";
        }
        int fs = cfg != null && cfg.getFontSize() != null ? Math.max(36, Math.min(76, cfg.getFontSize())) : 54;
        return StyleSceneDto.PhongcachSubtitleConfigDto.builder()
                .enabled(enabled && !"none".equals(mode))
                .mode("none".equals(mode) && enabled ? "karaoke" : mode)
                .position(pos)
                .fontSize(fs)
                .build();
    }

    private static StyleSceneDto.PhongcachSubtitleConfigDto readSubtitleConfigJson(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return MAPPER.readValue(json, StyleSceneDto.PhongcachSubtitleConfigDto.class);
        } catch (Exception ex) {
            return null;
        }
    }

    private static String writeSubtitleConfigJson(StyleSceneDto.PhongcachSubtitleConfigDto cfg) {
        if (cfg == null) return null;
        try {
            return MAPPER.writeValueAsString(cfg);
        } catch (Exception ex) {
            return null;
        }
    }

    private static List<StyleSceneSegmentDto> readSegmentsJson(String json) {
        if (json == null || json.isBlank()) return Collections.emptyList();
        try {
            return MAPPER.readValue(json, new TypeReference<List<StyleSceneSegmentDto>>() {});
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    private static String writeSegmentsJson(List<StyleSceneSegmentDto> list) {
        try {
            return MAPPER.writeValueAsString(list);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private static List<String> parseStringList(String json) {
        if (json == null || json.isBlank()) return Collections.emptyList();
        try {
            return MAPPER.readValue(json, new TypeReference<List<String>>() {});
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    private static String formatMmSs(int totalSec) {
        int s = Math.max(0, totalSec);
        int mins = s / 60;
        int rem = s % 60;
        return mins + ":" + (rem < 10 ? "0" + rem : String.valueOf(rem));
    }

    private static String buildShortTitle(String content, String fallback) {
        String oneLine = content.replaceAll("\\s+", " ").trim();
        if (oneLine.length() > 72) return oneLine.substring(0, 69) + "...";
        return oneLine.isBlank() ? fallback : oneLine;
    }

    public static String buildSceneWriterSystemPrompt(int duration, String extraDirective) {
        return buildSceneWriterSystemPrompt(duration, extraDirective, null);
    }

    public static String buildSceneWriterSystemPrompt(int duration, String extraDirective, List<String> techniques) {
        String base = """
                You are an expert Creative Technologist & Motion Graphics Director crafting deterministic 1080x1920 vertical HTML5 video scenes.
                Return ONLY a complete self-contained HTML5 document (`<!DOCTYPE html>...</html>`, NO markdown fences, NO explanations).

                MANDATORY TECHNICAL CONTRACT:
                1. Root container: `<div id="root" data-duration="%d" data-width="1080" data-height="1920" data-composition-id="main" style="position:relative;width:1080px;height:1920px;overflow:hidden;">`.
                2. In `<head>`, load ONLY self-hosted assets:
                   - `<link rel="stylesheet" href="/scene-runtime/fonts.css" />`
                   - `<script src="/scene-runtime/scene.js"></script>`
                   - `<script src="/scene-runtime/vendor/gsap.min.js"></script>`
                   - Optional Three.js ES module (whenever using 3D / ShaderMaterial): inside `<script type="module">`, import directly using:
                     `import * as THREE from '/scene-runtime/vendor/three.module.js';`
                     (Self-hosted companion `/scene-runtime/vendor/three.core.js` resolves automatically; NEVER use bare `from 'three'` or CDN URLs.)
                3. Every frame is controlled strictly by time `t` (in seconds, `0 <= t <= %d`) inside:
                   `window.VideoScene.define({ duration: %d, fps: 30, render: function(t) { ... } });`
                   NEVER run background `requestAnimationFrame` loops; all animation & WebGL/Three.js `renderer.render(scene, camera)` calls must execute strictly inside `render(t)`.
                4. STRICT SANDBOX BAN:
                   - NEVER use external URLs (`http://` or `https://`), `<video>`, `<audio>`, `fetch`, `XMLHttpRequest`, `localStorage`, `cookie`, `Math.random()`, `Date.now()`, `performance.now()`.
                   - Use `var rand = window.VideoScene.rng(12345);` for deterministic particle/noise layouts!
                   - Use `window.VideoScene.clamp`, `lerp`, `smoothstep`, `easeOutCubic`, `easeInOutCubic` for silky choreographed motion driven purely by `t` (or a paused `gsap.timeline({ paused: true })` scrubbed via `tl.time(t)`!).
                5. Render rich layered visuals (WebGL/GLSL shaders, Three.js 3D scenes, Canvas2D particles/lighting, SVG vectors, bold kinetic typography in Vietnamese with crisp diacritics using `Be Vietnam Pro` / `Oswald` / `Montserrat` / `Playfair Display` stacks) faithfully capturing the selected visual style AND turning every key beat and visual callout across 0s -> %ds cleanly (avoid full-sentence lower-third subtitle strips inside the HTML canvas, as Studio renders toggleable subtitles separately over the video)!
                """.formatted(duration, duration, duration, duration, duration);
        StringBuilder sb = new StringBuilder(base);
        if (techniques != null && !techniques.isEmpty()) {
            sb.append("\nRENDERING STACK CONTRACT FOR THIS STYLE (").append(String.join(", ", techniques)).append("):\n");
            if (techniques.contains("three")) {
                sb.append("- `three`: Load `/scene-runtime/vendor/three.module.js` via `<script type=\"module\">`, instantiate `new THREE.WebGLRenderer({ canvas, antialias: true, alpha: true, preserveDrawingBuffer: true })` with `renderer.setPixelRatio(1); renderer.setSize(1080, 1920, false);`, update uniforms/transforms from `t`, and invoke `renderer.render(scene, camera)` inside `VideoScene.define({ render(t) })`.\n");
            }
            if (techniques.contains("webgl-shader")) {
                sb.append("- `webgl-shader`: Author rich procedural GLSL vertex/fragment shaders (noise, lensing, distortion, volumetric glow, caustics) via WebGL/WebGL2 or `THREE.ShaderMaterial` driven by uniform `u_time = t` on a full-bleed `1080x1920` `<canvas>`, plus a CSS fallback background under the canvas.\n");
            }
            if (techniques.contains("canvas2d")) {
                sb.append("- `canvas2d`: Draw layered 1080x1920 procedural 2D graphics (glow paths, particle systems seeded via `VideoScene.rng`, crisp data charts, strokes) synced directly to `t`.\n");
            }
            if (techniques.contains("svg")) {
                sb.append("- `svg`: Craft clean vector geometry/diagrams with `<svg>` (stroke-dasharray/stroke-dashoffset, transforms, masks) animated via `t`.\n");
            }
            if (techniques.contains("dom")) {
                sb.append("- `dom`: Layer HUD watch cards, badges, and kinetic typography above `<canvas>` with explicit positioning and `z-index` so text remains sharp over the shader.\n");
            }
        }
        if (extraDirective != null && !extraDirective.isBlank()) {
            sb.append("\nADDITIONAL CREATIVE & STYLE DIRECTIVES:\n").append(extraDirective.trim());
        }
        return sb.toString();
    }

    private static String buildSceneWriterUserPrompt(
            String templateId,
            String templateName,
            String blurb,
            String genre,
            List<String> techniques,
            String content,
            int duration
    ) {
        return "Style #" + templateId + ": " + templateName
                + (genre != null && !genre.isBlank() ? "\nGenre: " + genre : "")
                + (techniques != null && !techniques.isEmpty() ? "\nTechniques: " + String.join(", ", techniques) : "")
                + (blurb != null && !blurb.isBlank() ? "\nStyle direction: " + blurb : "")
                + "\nTarget duration: " + duration + " seconds (1080x1920 vertical 9:16)."
                + "\n\nUser Vietnamese Content to animate:\n" + content;
    }
}
