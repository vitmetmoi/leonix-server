package com.example.myapp.features.aieditor;

import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.aieditor.dto.AiEditorDtos.*;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.marketing.MarketingConfigService;
import com.example.myapp.features.marketing.MarketingFeatureConfig;
import com.example.myapp.features.marketing.MarketingLlmHelper;
import com.example.myapp.features.script.ScriptLlmClient;
import com.example.myapp.features.upload.MediaOwnershipService;
import com.example.myapp.features.voice.VoiceService;
import com.example.myapp.features.voice.dto.VoiceSynthesizeRequest;
import com.example.myapp.features.voice.dto.VoiceSynthesizeResponse;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiEditorService {

    private final AiEditorProjectRepository projectRepository;
    private final MarketingConfigService marketingConfigService;
    private final MarketingLlmHelper marketingLlmHelper;
    private final FfmpegMediaService ffmpegMediaService;
    private final VoiceService voiceService;
    private final WalletService walletService;
    private final AiJobService aiJobService;
    private final ObjectMapper objectMapper;
    private final MediaOwnershipService mediaOwnershipService;

    public AiEditorConfigDto getConfig() {
        MarketingFeatureConfig cfg = marketingConfigService.getOrCreateConfig();
        return AiEditorConfigDto.builder()
                .planCost(cfg.getAiEditorPlanCost() != null ? cfg.getAiEditorPlanCost() : new BigDecimal("490.00"))
                .ffmpegAvailable(ffmpegMediaService.isAvailable())
                .sttConfigured(cfg.getSttEndpointUrl() != null && !cfg.getSttEndpointUrl().isBlank())
                .build();
    }

    @Transactional(readOnly = true)
    public List<AiEditorProjectDto> listProjects(User user) {
        return projectRepository.findByUserIdOrderByUpdatedAtDesc(user.getId())
                .stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AiEditorProjectDto> getQueue(User user, int limit) {
        int safeLimit = Math.max(1, Math.min(50, limit));
        List<AiEditorProjectDto> all = listProjects(user);
        return all.size() > safeLimit ? all.subList(0, safeLimit) : all;
    }

    @Transactional
    public void deleteProject(User user, String editorUuid) {
        AiEditorProject project = projectRepository.findByEditorUuidAndUserId(editorUuid, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("AiEditorProject", "editorUuid", editorUuid));
        projectRepository.delete(project);
    }

    public PlanAiEditorResponse planEdl(User user, PlanAiEditorRequest req) {
        if (req == null || req.getSourceMedia() == null || req.getSourceMedia().isEmpty()) {
            throw new IllegalArgumentException("Vui lòng thêm ít nhất 1 video hoặc ảnh trước.");
        }
        if (req.getSourceMedia().size() > 24) {
            throw new IllegalArgumentException("Tối đa 24 tệp video & ảnh cho mỗi dự án AI Editor.");
        }
        if (req.getPrompt() == null || req.getPrompt().isBlank()) {
            throw new IllegalArgumentException("Vui lòng mô tả video bạn muốn tạo.");
        }

        // Probe real video durations via FFmpeg
        List<AiEditorMediaInput> probedMedia = new ArrayList<>();
        StringBuilder manifestSb = new StringBuilder();
        for (int i = 0; i < req.getSourceMedia().size(); i++) {
            AiEditorMediaInput item = req.getSourceMedia().get(i);
            boolean isImage = "IMAGE".equalsIgnoreCase(item.getMediaType()) || isImageUrl(item.getUrl());
            double dur = item.getDurationSeconds() > 0 ? item.getDurationSeconds() : (isImage ? 4.0 : 8.0);
            Integer w = item.getWidth();
            Integer h = item.getHeight();
            if (!isImage && ffmpegMediaService.isAvailable()) {
                try {
                    FfmpegMediaService.VideoStreamInfo info = ffmpegMediaService.probeMediaUrl(item.getUrl());
                    if (info.durationSeconds() > 0) dur = info.durationSeconds();
                    if (info.width() > 0) w = info.width();
                    if (info.height() > 0) h = info.height();
                } catch (Exception ex) {
                    log.debug("Probe warning for {}: {}", item.getUrl(), ex.getMessage());
                }
            }
            probedMedia.add(AiEditorMediaInput.builder()
                    .url(item.getUrl())
                    .mediaType(isImage ? "IMAGE" : "VIDEO")
                    .name(item.getName() != null ? item.getName() : ("Clip #" + (i + 1)))
                    .durationSeconds(dur)
                    .width(w)
                    .height(h)
                    .build());

            manifestSb.append(String.format(Locale.US,
                    "- mediaIndex=%d | type=%s | name=\"%s\" | duration=%.1fs\n",
                    i, isImage ? "IMAGE" : "VIDEO", item.getName() != null ? item.getName() : "Media " + (i + 1), dur));
        }

        AiEditorConfigDto cfg = getConfig();
        BigDecimal planCost = cfg.getPlanCost();
        String txRef = "aied_plan_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        if (planCost.signum() > 0) {
            walletService.reserveCredits(user, planCost, txRef);
        }

        try {
            String targetDur = req.getTargetDuration() != null ? req.getTargetDuration() : "auto";
            String style = req.getStyle() != null ? req.getStyle() : "auto";
            String aspect = req.getAspectRatio() != null ? req.getAspectRatio() : "9:16";

            String sysPrompt = """
                    You are an AI Video Director & Montage Editor for LeoNix Studio.
                    Select the best ordering and trim ranges from the user's media list to craft a compelling edited video.
                    Output STRICT JSON object ONLY:
                    {
                      "scenes": [
                        {
                          "mediaIndex": 0,
                          "startSec": 0.0,
                          "endSec": 3.5,
                          "overlayText": "Short on-screen title or empty string",
                          "voiceoverText": "Vietnamese voiceover line or caption text for this scene",
                          "reason": "Why this cut works"
                        }
                      ]
                    }
                    Rules:
                    - Keep `startSec >= 0` and `endSec <= media duration`. Every scene should be 1.5s to 8s.
                    - If total target duration is specified (%s), aim total scenes sum close to it.
                    - Style: %s, Framing: %s.
                    - %s
                    """.formatted(
                    targetDur,
                    style,
                    aspect,
                    req.isEnableVoiceover()
                            ? "Write natural, engaging Vietnamese narration in `voiceoverText` for each scene."
                            : "Keep `voiceoverText` brief or empty unless captions/subtitles need highlight lines."
            );

            String userPrompt = "Yêu cầu người dùng:\n" + req.getPrompt().trim()
                    + "\n\nDanh sách media đầu vào:\n" + manifestSb;

            ScriptLlmClient.RawCompletionResult raw = marketingLlmHelper.complete(
                    sysPrompt, userPrompt, manifestSb.toString(), "vi", 4096
            );
            JsonNode root = marketingLlmHelper.parseJsonResult(raw != null ? raw.text() : "");
            List<AiEditorEdlScene> edl = normalizeEdlScenes(root, probedMedia);
            if (edl.isEmpty()) {
                throw new IllegalStateException("AI chưa tạo được kịch bản cắt dựng hợp lệ.");
            }

            if (planCost.signum() > 0) {
                walletService.settleCredits(user, planCost, txRef);
            }
            Wallet wallet = walletService.getOrCreateWallet(user);

            String editorUuid = (req.getEditorUuid() != null && !req.getEditorUuid().isBlank())
                    ? req.getEditorUuid().trim()
                    : "ed_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
            AiEditorProject project = projectRepository.findByEditorUuidAndUserId(editorUuid, user.getId())
                    .orElseGet(() -> AiEditorProject.builder().editorUuid(editorUuid).user(user).build());
            project.setProjectId(req.getProjectId());
            project.setTitle(req.getTitle() != null && !req.getTitle().isBlank() ? req.getTitle().trim() : "Dự án AI Editor");
            project.setPrompt(req.getPrompt().trim());
            project.setAspectRatio(aspect);
            project.setTargetDuration(targetDur);
            project.setStyle(style);
            project.setEnableVoiceover(req.isEnableVoiceover());
            project.setEnableSubtitles(req.isEnableSubtitles());
            project.setEnableBgm(req.isEnableBgm());
            project.setKeepOriginalAudio(req.isKeepOriginalAudio());
            project.setSourceMediaJson(writeJson(probedMedia));
            project.setEdlJson(writeJson(edl));
            project.setStatus("PLANNED");
            projectRepository.save(project);

            return PlanAiEditorResponse.builder()
                    .editorUuid(editorUuid)
                    .probedMedia(probedMedia)
                    .edl(edl)
                    .chargedCredits(planCost)
                    .availableBalance(wallet.getAvailable())
                    .build();
        } catch (RuntimeException ex) {
            if (planCost.signum() > 0) {
                walletService.refundCredits(user, planCost, txRef);
            }
            throw ex;
        }
    }

    @Transactional
    public RenderAiEditorResponse renderProject(User user, RenderAiEditorRequest req) {
        if (req == null || req.getSourceMedia() == null || req.getSourceMedia().isEmpty()
                || req.getEdl() == null || req.getEdl().isEmpty()) {
            throw new IllegalArgumentException("Thiếu danh sách media hoặc kịch bản phân cảnh EDL.");
        }
        if (req.getEdl().size() > 32) {
            throw new IllegalArgumentException("Tối đa 32 phân cảnh cho mỗi lần dựng.");
        }
        req.getSourceMedia().forEach(media -> {
            if (media != null) mediaOwnershipService.requireReadable(user, media.getUrl());
        });

        List<FfmpegMediaService.AiEditorClipSpec> clipSpecs = new ArrayList<>();
        BigDecimal totalVoiceCost = BigDecimal.ZERO;
        StringBuilder srtSb = new StringBuilder();
        double cumulative = 0.0;
        int srtIdx = 1;

        for (AiEditorEdlScene scene : req.getEdl()) {
            if (scene.getMediaIndex() < 0 || scene.getMediaIndex() >= req.getSourceMedia().size()) {
                continue;
            }
            AiEditorMediaInput media = req.getSourceMedia().get(scene.getMediaIndex());
            boolean isImg = "IMAGE".equalsIgnoreCase(media.getMediaType()) || isImageUrl(media.getUrl());
            double start = Math.max(0.0, scene.getStartSec());
            double end = Math.max(start + 1.0, scene.getEndSec());
            double dur = end - start;

            String voiceAudioUrl = null;
            String voText = scene.getVoiceoverText() != null ? scene.getVoiceoverText().trim() : "";
            String overlay = scene.getOverlayText() != null ? scene.getOverlayText().trim() : "";

            if (req.isEnableVoiceover() && !voText.isEmpty()
                    && req.getProvider() != null && !req.getProvider().isBlank()) {
                VoiceSynthesizeResponse tts = voiceService.synthesize(user, VoiceSynthesizeRequest.builder()
                        .provider(req.getProvider())
                        .modelId(req.getModelId())
                        .voiceId(req.getVoiceId())
                        .languageCode(req.getLanguageCode() != null ? req.getLanguageCode() : "vi")
                        .speed(req.getSpeed() != null ? req.getSpeed() : 1.0)
                        .pitch(req.getPitch() != null ? req.getPitch().doubleValue() : 0.0)
                        .emotion(req.getEmotion())
                        .text(voText)
                        .build());
                voiceAudioUrl = tts.getAudioUrl();
                if (tts.getCostCredits() != null) {
                    totalVoiceCost = totalVoiceCost.add(tts.getCostCredits());
                }
            }

            String captionText = !voText.isEmpty() ? voText : overlay;
            if (req.isEnableSubtitles() && !captionText.isEmpty()) {
                srtSb.append(srtIdx++).append('\n')
                        .append(VoiceService.formatSrtTime(cumulative)).append(" --> ")
                        .append(VoiceService.formatSrtTime(cumulative + dur)).append('\n')
                        .append(captionText).append("\n\n");
            }
            cumulative += dur;

            clipSpecs.add(new FfmpegMediaService.AiEditorClipSpec(
                    media.getUrl(),
                    isImg,
                    start,
                    end,
                    !captionText.isEmpty() ? captionText : overlay,
                    voiceAudioUrl
            ));
        }

        if (clipSpecs.isEmpty()) {
            throw new IllegalArgumentException("Không có cảnh cắt hợp lệ nào trong EDL.");
        }

        FfmpegMediaService.MixOutcome out = ffmpegMediaService.renderAiEditorTimeline(
                new FfmpegMediaService.AiEditorTimelineSpec(
                        clipSpecs,
                        req.getAspectRatio() != null ? req.getAspectRatio() : "9:16",
                        req.isKeepOriginalAudio(),
                        req.isEnableSubtitles(),
                        req.isEnableBgm() ? req.getMusicUrl() : null,
                        req.isEnableBgm() ? req.getTrackId() : null,
                        req.isEnableBgm() ? (req.getBgmVolume() != null ? req.getBgmVolume() : 0.2) : 0.0,
                        req.getEditorUuid() != null ? req.getEditorUuid() : "ai_editor"
                )
        );
        if (!out.success() || out.outputUrl() == null) {
            throw new IllegalStateException(out.errorMessage() != null ? out.errorMessage() : "Xuất video AI Editor thất bại.");
        }

        String srtContent = req.isEnableSubtitles() && !srtSb.isEmpty() ? srtSb.toString().trim() : null;
        if (req.getEditorUuid() != null && !req.getEditorUuid().isBlank()) {
            projectRepository.findByEditorUuidAndUserId(req.getEditorUuid().trim(), user.getId())
                    .ifPresent(p -> {
                        p.setEdlJson(writeJson(req.getEdl()));
                        p.setOutputVideoUrl(out.outputUrl());
                        p.setSrtContent(srtContent);
                        p.setStatus("COMPLETED");
                        projectRepository.save(p);
                    });
        }

        AiJobResponse recorded = aiJobService.recordCompletedLocalJob(
                user,
                "VIDEO",
                "ai_editor",
                "ffmpeg-ai-editor",
                "leonix-ai-editor",
                "AI Editor: " + (req.getTitle() != null ? req.getTitle() : "Dựng video AI"),
                out.outputUrl(),
                srtContent,
                BigDecimal.ZERO
        );

        Wallet wallet = walletService.getOrCreateWallet(user);
        return RenderAiEditorResponse.builder()
                .editorUuid(req.getEditorUuid())
                .jobUuid(recorded != null ? recorded.getJobUuid() : UUID.randomUUID().toString())
                .videoUrl(out.outputUrl())
                .srtContent(srtContent)
                .durationSeconds(cumulative)
                .totalCostCredits(totalVoiceCost)
                .availableBalance(wallet.getAvailable())
                .build();
    }

    static List<AiEditorEdlScene> normalizeEdlScenes(JsonNode root, List<AiEditorMediaInput> mediaList) {
        if (root == null || mediaList == null || mediaList.isEmpty()) {
            return List.of();
        }
        JsonNode rawScenes = root.path("scenes");
        if (!rawScenes.isArray()) {
            return List.of();
        }
        List<AiEditorEdlScene> out = new ArrayList<>();
        int idx = 0;
        for (JsonNode s : rawScenes) {
            int mIdx = s.path("mediaIndex").asInt(0);
            if (mIdx < 0 || mIdx >= mediaList.size()) {
                mIdx = idx % mediaList.size();
            }
            AiEditorMediaInput m = mediaList.get(mIdx);
            double maxDur = Math.max(2.0, m.getDurationSeconds() > 0 ? m.getDurationSeconds() : 6.0);
            double start = Math.max(0.0, Math.min(maxDur - 1.0, s.path("startSec").asDouble(0.0)));
            double end = Math.max(start + 1.0, Math.min(maxDur, s.path("endSec").asDouble(Math.min(maxDur, start + 3.5))));
            out.add(AiEditorEdlScene.builder()
                    .sceneOrder(idx++)
                    .mediaIndex(mIdx)
                    .startSec(Math.round(start * 10.0) / 10.0)
                    .endSec(Math.round(end * 10.0) / 10.0)
                    .overlayText(s.path("overlayText").asText(""))
                    .voiceoverText(s.path("voiceoverText").asText(""))
                    .reason(s.path("reason").asText(""))
                    .build());
        }
        return out;
    }

    private static boolean isImageUrl(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase(Locale.ROOT).split("\\?")[0];
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png")
                || lower.endsWith(".webp") || lower.endsWith(".gif");
    }

    private AiEditorProjectDto toDto(AiEditorProject p) {
        return AiEditorProjectDto.builder()
                .editorUuid(p.getEditorUuid())
                .projectId(p.getProjectId())
                .title(p.getTitle())
                .prompt(p.getPrompt())
                .aspectRatio(p.getAspectRatio())
                .targetDuration(p.getTargetDuration())
                .style(p.getStyle())
                .enableVoiceover(Boolean.TRUE.equals(p.getEnableVoiceover()))
                .enableSubtitles(Boolean.TRUE.equals(p.getEnableSubtitles()))
                .enableBgm(Boolean.TRUE.equals(p.getEnableBgm()))
                .keepOriginalAudio(Boolean.TRUE.equals(p.getKeepOriginalAudio()))
                .sourceMedia(readList(p.getSourceMediaJson(), new TypeReference<>() {}))
                .edl(readList(p.getEdlJson(), new TypeReference<>() {}))
                .outputVideoUrl(p.getOutputVideoUrl())
                .srtContent(p.getSrtContent())
                .status(p.getStatus())
                .createdAt(p.getCreatedAt())
                .updatedAt(p.getUpdatedAt())
                .build();
    }

    private <T> List<T> readList(String json, TypeReference<List<T>> typeRef) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, typeRef);
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String writeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            return "[]";
        }
    }
}
