package com.example.myapp.features.workflow;

import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.dubbing.dto.DubSegmentDto;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.marketing.MarketingConfigService;
import com.example.myapp.features.marketing.MarketingFeatureConfig;
import com.example.myapp.features.marketing.MarketingLlmHelper;
import com.example.myapp.features.script.ScriptLlmClient;
import com.example.myapp.features.voice.VoiceService;
import com.example.myapp.features.voice.dto.VoiceSynthesizeRequest;
import com.example.myapp.features.voice.dto.VoiceSynthesizeResponse;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletService;
import com.example.myapp.features.workflow.dto.WorkflowDtos.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class WorkflowService {

    private final AiWorkflowRepository workflowRepository;
    private final MarketingConfigService marketingConfigService;
    private final MarketingLlmHelper marketingLlmHelper;
    private final WalletService walletService;
    private final VoiceService voiceService;
    private final FfmpegMediaService ffmpegMediaService;
    private final AiJobService aiJobService;
    private final ObjectMapper objectMapper;

    public WorkflowConfigDto getConfig() {
        MarketingFeatureConfig cfg = marketingConfigService.getOrCreateConfig();
        return WorkflowConfigDto.builder()
                .aiCostPerScene(cfg.getWorkflowAiCostPerScene() != null
                        ? cfg.getWorkflowAiCostPerScene() : new BigDecimal("99.00"))
                .editCost(cfg.getWorkflowEditCost() != null
                        ? cfg.getWorkflowEditCost() : new BigDecimal("149.00"))
                .ffmpegAvailable(ffmpegMediaService.isAvailable())
                .build();
    }

    @Transactional(readOnly = true)
    public List<WorkflowDto> listHistory(User user, Long projectId) {
        List<AiWorkflow> list = projectId != null
                ? workflowRepository.findByUserIdAndProjectIdOrderByUpdatedAtDesc(user.getId(), projectId)
                : workflowRepository.findByUserIdOrderByUpdatedAtDesc(user.getId());
        return list.stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<WorkflowDto> getQueue(User user, Long projectId, int limit) {
        int safeLimit = Math.max(1, Math.min(50, limit));
        List<WorkflowDto> all = listHistory(user, projectId);
        return all.size() > safeLimit ? all.subList(0, safeLimit) : all;
    }

    @Transactional
    public WorkflowDto saveWorkflow(User user, SaveWorkflowRequest req) {
        String uuid = (req.getWorkflowUuid() != null && !req.getWorkflowUuid().isBlank())
                ? req.getWorkflowUuid().trim()
                : "wf_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        AiWorkflow entity = workflowRepository.findByWorkflowUuidAndUserId(uuid, user.getId())
                .orElseGet(() -> AiWorkflow.builder()
                        .workflowUuid(uuid)
                        .user(user)
                        .build());

        entity.setProjectId(req.getProjectId());
        entity.setTitle(req.getTitle() != null && !req.getTitle().isBlank()
                ? req.getTitle().trim() : "Workflow chưa đặt tên");
        entity.setNodesJson(writeJson(req.getNodes() != null ? req.getNodes() : List.of()));
        entity.setEdgesJson(writeJson(req.getEdges() != null ? req.getEdges() : List.of()));
        if (req.getViewportJson() != null) {
            entity.setViewportJson(req.getViewportJson());
        }
        if (req.getFinalVideoUrl() != null) {
            entity.setFinalVideoUrl(req.getFinalVideoUrl());
        }
        return toDto(workflowRepository.save(entity));
    }

    @Transactional
    public void deleteWorkflow(User user, String uuid) {
        AiWorkflow entity = workflowRepository.findByWorkflowUuidAndUserId(uuid, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("AiWorkflow", "workflowUuid", uuid));
        workflowRepository.delete(entity);
    }

    public AiGenerateWorkflowResponse aiGenerate(User user, AiGenerateWorkflowRequest req) {
        if (req == null || req.getPrompt() == null || req.getPrompt().isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập ý tưởng hoặc kịch bản.");
        }

        int maxScenes = req.getSceneCount() != null && req.getSceneCount() >= 2
                ? Math.min(12, req.getSceneCount())
                : 8;
        String duration = req.getDuration() != null && !req.getDuration().isBlank() ? req.getDuration().trim() : "5s";
        String aspect = req.getAspectRatio() != null && !req.getAspectRatio().isBlank() ? req.getAspectRatio().trim() : "16:9";
        String linkMode = req.getLinkMode() != null && !req.getLinkMode().isBlank() ? req.getLinkMode().trim() : "auto";
        String inputType = "script".equalsIgnoreCase(req.getInputType()) ? "script" : "idea";

        WorkflowConfigDto cfg = getConfig();
        BigDecimal perSceneCost = cfg.getAiCostPerScene();
        BigDecimal reserveTotal = perSceneCost.multiply(BigDecimal.valueOf(maxScenes)).setScale(2, RoundingMode.HALF_UP);
        String txRef = "wf_ai_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);

        if (reserveTotal.signum() > 0) {
            walletService.reserveCredits(user, reserveTotal, txRef);
        }

        try {
            String systemPrompt = """
                    You are an AI Video Production Workflow Architect.
                    Build a coherent node-graph JSON for producing a short AI video in LeoNix Studio.
                    Use ONLY node types: "TEXT", "IMAGE", "VIDEO".
                    - "TEXT" node holds global visual style / character consistency instructions (`text`).
                    - "IMAGE" node holds character/product reference image description (`prompt`).
                    - "VIDEO" node represents one rendered shot with: `title`, `prompt` (detailed visual motion prompt in Vietnamese or English as appropriate), `narrationText` (concise voiceover in Vietnamese), `overlayText` (short punchy on-screen caption), `duration` ("%s"), `aspectRatio` ("%s").
                    Output strict JSON object ONLY:
                    {
                      "title": "Project title",
                      "nodes": [
                        {"id":"text-1","type":"TEXT","title":"Phong cách chung","text":"..."},
                        {"id":"img-1","type":"IMAGE","title":"Nhân vật chính","prompt":"..."},
                        {"id":"vid-1","type":"VIDEO","title":"Cảnh 1","prompt":"...","narrationText":"...","overlayText":"...","duration":"%s","aspectRatio":"%s"}
                      ],
                      "edges": [
                        {"id":"e1","source":"text-1","target":"vid-1"},
                        {"id":"e2","source":"img-1","target":"vid-1"}
                      ]
                    }
                    """.formatted(duration, aspect, duration, aspect);

            String userPrompt = "Loại đầu vào: " + ("script".equals(inputType) ? "Kịch bản chi tiết" : "Ý tưởng thô")
                    + "\nSố cảnh mục tiêu: tối đa " + maxScenes
                    + "\nChế độ nối cảnh: " + linkMode
                    + "\nNội dung: " + req.getPrompt().trim();

            ScriptLlmClient.RawCompletionResult raw = marketingLlmHelper.complete(
                    systemPrompt,
                    userPrompt,
                    req.getPrompt().trim(),
                    "vi",
                    4096
            );
            JsonNode root = marketingLlmHelper.parseJsonResult(raw != null ? raw.text() : "");
            ParsedGraph parsed = normalizeGeneratedGraph(root, duration, aspect, maxScenes);

            if (parsed.nodes().isEmpty()) {
                throw new IllegalStateException("LLM không trả về node hợp lệ nào.");
            }

            long actualScenes = Math.max(1L, parsed.nodes().stream()
                    .filter(n -> "VIDEO".equalsIgnoreCase(n.getType()))
                    .count());
            actualScenes = Math.min(actualScenes, maxScenes);

            BigDecimal charged = perSceneCost.multiply(BigDecimal.valueOf(actualScenes)).setScale(2, RoundingMode.HALF_UP);
            BigDecimal refund = reserveTotal.subtract(charged).max(BigDecimal.ZERO);

            if (charged.signum() > 0) {
                walletService.settleCredits(user, charged, txRef);
            }
            if (refund.signum() > 0) {
                walletService.refundCredits(user, refund, txRef + "_diff");
            }
            Wallet wallet = walletService.getOrCreateWallet(user);

            return AiGenerateWorkflowResponse.builder()
                    .title(parsed.title())
                    .nodes(parsed.nodes())
                    .edges(parsed.edges())
                    .sceneCount((int) actualScenes)
                    .chargedCredits(charged)
                    .refundedCredits(refund)
                    .availableBalance(wallet.getAvailable())
                    .build();
        } catch (RuntimeException ex) {
            if (reserveTotal.signum() > 0) {
                walletService.refundCredits(user, reserveTotal, txRef);
            }
            throw ex;
        }
    }

    public AiEditWorkflowResponse aiEdit(User user, AiEditWorkflowRequest req) {
        if (req == null || req.getInstruction() == null || req.getInstruction().isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập yêu cầu chỉnh sửa workflow.");
        }
        if (req.getNodes() == null || req.getNodes().isEmpty()) {
            throw new IllegalArgumentException("Canvas hiện chưa có node nào để chỉnh sửa.");
        }

        WorkflowConfigDto cfg = getConfig();
        BigDecimal fee = cfg.getEditCost();
        String txRef = "wf_edit_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);

        if (fee.signum() > 0) {
            walletService.reserveCredits(user, fee, txRef);
        }

        try {
            String systemPrompt = """
                    You are an AI Video Workflow Editor. Modify the supplied workflow graph JSON according to the user's instruction.
                    If `selectedNodeId` is specified, modify ONLY that node and keep all other nodes and edges untouched.
                    Preserve valid `id`, `type` ("TEXT"|"IMAGE"|"VIDEO"), `x`, `y`, `title`, `text`, `prompt`, `narrationText`, `overlayText`, `duration`, `aspectRatio`.
                    Respond strictly with valid JSON object: { "title": "...", "nodes": [...], "edges": [...] }.
                    """;

            String currentJson = writeJson(Map.of(
                    "title", req.getTitle() != null ? req.getTitle() : "Workflow",
                    "selectedNodeId", req.getSelectedNodeId() != null ? req.getSelectedNodeId() : "",
                    "nodes", req.getNodes(),
                    "edges", req.getEdges() != null ? req.getEdges() : List.of()
            ));

            String userPrompt = "Yêu cầu sửa: " + req.getInstruction().trim()
                    + (req.getSelectedNodeId() != null && !req.getSelectedNodeId().isBlank()
                    ? "\nCHỈ sửa node có id = " + req.getSelectedNodeId()
                    : "");

            ScriptLlmClient.RawCompletionResult raw = marketingLlmHelper.complete(
                    systemPrompt,
                    userPrompt,
                    currentJson,
                    "vi",
                    4096
            );
            JsonNode root = marketingLlmHelper.parseJsonResult(raw != null ? raw.text() : "");
            if (root == null || !root.has("nodes") || !root.get("nodes").isArray() || root.get("nodes").isEmpty()) {
                throw new IllegalStateException("AI không tạo được cấu trúc chỉnh sửa hợp lệ (đã hoàn phí).");
            }

            ParsedGraph parsed = normalizeGeneratedGraph(root, "5s", "16:9", 16);
            if (req.getSelectedNodeId() != null && !req.getSelectedNodeId().isBlank()) {
                // Keep untouched nodes exact, replace only selected node from AI output
                Map<String, WorkflowNodeDto> updatedById = new HashMap<>();
                for (WorkflowNodeDto n : parsed.nodes()) {
                    updatedById.put(n.getId(), n);
                }
                WorkflowNodeDto patchedSelected = updatedById.get(req.getSelectedNodeId());
                if (patchedSelected != null) {
                    List<WorkflowNodeDto> mergedNodes = new ArrayList<>();
                    for (WorkflowNodeDto orig : req.getNodes()) {
                        mergedNodes.add(orig.getId().equals(req.getSelectedNodeId()) ? patchedSelected : orig);
                    }
                    parsed = new ParsedGraph(
                            parsed.title() != null ? parsed.title() : req.getTitle(),
                            mergedNodes,
                            req.getEdges() != null ? req.getEdges() : List.of()
                    );
                }
            }

            if (fee.signum() > 0) {
                walletService.settleCredits(user, fee, txRef);
            }
            Wallet wallet = walletService.getOrCreateWallet(user);

            return AiEditWorkflowResponse.builder()
                    .title(parsed.title())
                    .nodes(parsed.nodes())
                    .edges(parsed.edges())
                    .chargedCredits(fee)
                    .availableBalance(wallet.getAvailable())
                    .build();
        } catch (RuntimeException ex) {
            if (fee.signum() > 0) {
                walletService.refundCredits(user, fee, txRef);
            }
            throw ex;
        }
    }

    @Transactional
    public AssembleWorkflowResponse assembleMovie(User user, AssembleWorkflowRequest req) {
        if (req == null || req.getClips() == null || req.getClips().isEmpty()) {
            throw new IllegalArgumentException("Chưa có clip video hoàn thành để dựng phim.");
        }

        List<AssembleClipItem> validClips = req.getClips().stream()
                .filter(c -> c.getVideoUrl() != null && !c.getVideoUrl().isBlank())
                .toList();
        if (validClips.isEmpty()) {
            throw new IllegalArgumentException("Không có clip hợp lệ để ghép.");
        }

        List<String> processedClipUrls = new ArrayList<>();
        BigDecimal voiceCostSum = BigDecimal.ZERO;

        for (int i = 0; i < validClips.size(); i++) {
            AssembleClipItem clip = validClips.get(i);
            String narr = clip.getNarrationText() != null ? clip.getNarrationText().trim() : "";
            String overlay = clip.getOverlayText() != null ? clip.getOverlayText().trim() : "";

            if (narr.isEmpty() && overlay.isEmpty()) {
                processedClipUrls.add(clip.getVideoUrl().trim());
                continue;
            }

            // Prepare optional narration TTS + burn-in caption overlay via FFmpeg renderDubbedVideo
            FfmpegMediaService.VideoStreamInfo info;
            try {
                info = ffmpegMediaService.probeMediaUrl(clip.getVideoUrl().trim());
            } catch (Exception ex) {
                info = new FfmpegMediaService.VideoStreamInfo(1280, 720, true, 5.0);
            }
            double dur = info.durationSeconds() > 0 ? info.durationSeconds() : 5.0;

            List<FfmpegMediaService.DubAudioSegment> audioSegments = new ArrayList<>();
            if (!narr.isEmpty() && req.getProvider() != null && !req.getProvider().isBlank()) {
                VoiceSynthesizeResponse tts = voiceService.synthesize(user, VoiceSynthesizeRequest.builder()
                        .provider(req.getProvider())
                        .modelId(req.getModelId())
                        .voiceId(req.getVoiceId())
                        .languageCode(req.getLanguageCode() != null ? req.getLanguageCode() : "vi")
                        .speed(req.getSpeed() != null ? req.getSpeed() : 1.0)
                        .pitch(req.getPitch() != null ? req.getPitch().doubleValue() : 0.0)
                        .emotion(req.getEmotion())
                        .text(narr)
                        .build());
                if (tts.getCostCredits() != null) {
                    voiceCostSum = voiceCostSum.add(tts.getCostCredits());
                }
                audioSegments.add(new FfmpegMediaService.DubAudioSegment(
                        tts.getAudioUrl(),
                        0.0,
                        dur,
                        !overlay.isEmpty() ? overlay : narr
                ));
            } else if (!overlay.isEmpty()) {
                audioSegments.add(new FfmpegMediaService.DubAudioSegment(
                        null,
                        0.0,
                        dur,
                        overlay
                ));
            }

            boolean hasAudioDub = audioSegments.stream().anyMatch(a -> a.audioUrl() != null && !a.audioUrl().isBlank());
            boolean hasText = !overlay.isEmpty() || Boolean.TRUE.equals(req.getBurnCaptions());

            FfmpegMediaService.MixOutcome clipOut = ffmpegMediaService.renderDubbedVideo(
                    new FfmpegMediaService.DubRenderSpec(
                            clip.getVideoUrl().trim(),
                            hasAudioDub ? "VOICEOVER" : "SUBTITLE_ONLY",
                            audioSegments,
                            false,
                            false,
                            hasAudioDub ? 0.35 : 1.0,
                            1.0,
                            null,
                            null,
                            0.0,
                            hasText,
                            null,
                            null,
                            false,
                            "Montserrat",
                            5,
                            "#FFFFFF",
                            "#FDE047",
                            "#000000",
                            3,
                            false,
                            false,
                            84,
                            "wf_clip_" + i
                    )
            );
            if (!clipOut.success() || clipOut.outputUrl() == null) {
                throw new IllegalStateException(clipOut.errorMessage() != null
                        ? clipOut.errorMessage() : "Xử lý cảnh #" + (i + 1) + " thất bại.");
            }
            processedClipUrls.add(clipOut.outputUrl());
        }

        double bgmVol = req.getBgmVolume() != null ? req.getBgmVolume() : 0.2;
        FfmpegMediaService.MixOutcome finalOut = ffmpegMediaService.exportConcatenatedVideo(
                processedClipUrls,
                req.getMusicUrl(),
                req.getTrackId(),
                bgmVol,
                "workflow_" + (req.getWorkflowUuid() != null ? req.getWorkflowUuid() : "export")
        );
        if (!finalOut.success() || finalOut.outputUrl() == null) {
            throw new IllegalStateException(
                    finalOut.errorMessage() != null ? finalOut.errorMessage() : "Ghép phim Workflow thất bại."
            );
        }

        if (req.getWorkflowUuid() != null && !req.getWorkflowUuid().isBlank()) {
            workflowRepository.findByWorkflowUuidAndUserId(req.getWorkflowUuid().trim(), user.getId())
                    .ifPresent(wf -> {
                        wf.setFinalVideoUrl(finalOut.outputUrl());
                        workflowRepository.save(wf);
                    });
        }

        AiJobResponse recorded = aiJobService.recordCompletedLocalJob(
                user,
                "VIDEO",
                "workflow_assemble",
                "ffmpeg-workflow-assemble",
                "leonix-ffmpeg",
                "Workflow: " + (req.getTitle() != null ? req.getTitle() : "Dựng phim AI"),
                finalOut.outputUrl(),
                null,
                BigDecimal.ZERO
        );

        Wallet wallet = walletService.getOrCreateWallet(user);
        return AssembleWorkflowResponse.builder()
                .jobUuid(recorded != null ? recorded.getJobUuid() : UUID.randomUUID().toString())
                .videoUrl(finalOut.outputUrl())
                .clipCount(processedClipUrls.size())
                .totalCostCredits(voiceCostSum)
                .availableBalance(wallet.getAvailable())
                .build();
    }

    private record ParsedGraph(String title, List<WorkflowNodeDto> nodes, List<WorkflowEdgeDto> edges) {}

    static ParsedGraph normalizeGeneratedGraph(JsonNode root, String defDur, String defAspect, int maxScenes) {
        if (root == null) {
            return new ParsedGraph("Workflow mới", List.of(), List.of());
        }
        String title = root.path("title").asText("Workflow AI mới");
        List<WorkflowNodeDto> nodes = new ArrayList<>();
        int textIdx = 0;
        int imgIdx = 0;
        int vidIdx = 0;

        JsonNode rawNodes = root.path("nodes");
        if (rawNodes.isArray()) {
            for (JsonNode n : rawNodes) {
                if (nodes.size() >= 24) break;
                String rawType = n.path("type").asText("VIDEO").toUpperCase(Locale.ROOT);
                if (!rawType.equals("TEXT") && !rawType.equals("IMAGE") && !rawType.equals("VIDEO")) {
                    rawType = "VIDEO";
                }
                if (rawType.equals("VIDEO") && vidIdx >= maxScenes) {
                    continue;
                }
                String id = n.path("id").asText("");
                if (id.isBlank()) {
                    id = rawType.toLowerCase(Locale.ROOT) + "-" + (nodes.size() + 1);
                }

                double defaultX;
                double defaultY;
                if (rawType.equals("TEXT")) {
                    defaultX = 60;
                    defaultY = 80 + (textIdx++) * 220;
                } else if (rawType.equals("IMAGE")) {
                    defaultX = 60;
                    defaultY = 320 + (imgIdx++) * 240;
                } else {
                    defaultX = 430 + (vidIdx) * 340;
                    defaultY = 160;
                    vidIdx++;
                }

                double x = n.has("x") && n.get("x").isNumber() ? n.get("x").asDouble(defaultX) : defaultX;
                double y = n.has("y") && n.get("y").isNumber() ? n.get("y").asDouble(defaultY) : defaultY;

                nodes.add(WorkflowNodeDto.builder()
                        .id(id)
                        .type(rawType)
                        .x(x)
                        .y(y)
                        .title(n.path("title").asText(rawType + " Node"))
                        .text(n.path("text").asText(""))
                        .prompt(n.path("prompt").asText(""))
                        .imageUrl(n.path("imageUrl").asText(""))
                        .modelId(n.path("modelId").asText(""))
                        .duration(n.path("duration").asText(defDur))
                        .resolution(n.path("resolution").asText("720p"))
                        .aspectRatio(n.path("aspectRatio").asText(defAspect))
                        .narrationText(n.path("narrationText").asText(""))
                        .overlayText(n.path("overlayText").asText(""))
                        .status(n.path("status").asText("IDLE"))
                        .build());
            }
        }

        Set<String> validIds = new HashSet<>();
        for (WorkflowNodeDto n : nodes) validIds.add(n.getId());

        List<WorkflowEdgeDto> edges = new ArrayList<>();
        JsonNode rawEdges = root.path("edges");
        if (rawEdges.isArray()) {
            int eIdx = 1;
            for (JsonNode e : rawEdges) {
                String src = e.path("source").asText("");
                String tgt = e.path("target").asText("");
                if (src.isBlank() || tgt.isBlank() || src.equals(tgt)) continue;
                if (!validIds.contains(src) || !validIds.contains(tgt)) continue;
                edges.add(WorkflowEdgeDto.builder()
                        .id(e.path("id").asText("edge-" + (eIdx++)))
                        .source(src)
                        .target(tgt)
                        .build());
            }
        }

        return new ParsedGraph(title, nodes, edges);
    }

    private WorkflowDto toDto(AiWorkflow entity) {
        List<WorkflowNodeDto> nodes;
        List<WorkflowEdgeDto> edges;
        try {
            nodes = objectMapper.readValue(entity.getNodesJson(), new TypeReference<>() {});
        } catch (Exception ex) {
            nodes = List.of();
        }
        try {
            edges = objectMapper.readValue(entity.getEdgesJson(), new TypeReference<>() {});
        } catch (Exception ex) {
            edges = List.of();
        }
        return WorkflowDto.builder()
                .workflowUuid(entity.getWorkflowUuid())
                .projectId(entity.getProjectId())
                .title(entity.getTitle())
                .nodes(nodes)
                .edges(edges)
                .viewportJson(entity.getViewportJson())
                .finalVideoUrl(entity.getFinalVideoUrl())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    private String writeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            return "[]";
        }
    }
}
