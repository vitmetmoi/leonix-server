package com.example.myapp.features.marketing;

import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.marketing.dto.CreateStyleSceneRequest;
import com.example.myapp.features.marketing.dto.StyleSceneDto;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.features.script.ScriptLlmClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PhongcachService {

    private final MarketingConfigService configService;
    private final WorkspaceRunService workspaceRunService;
    private final MarketingLlmHelper llmHelper;
    private final StyleSceneValidator validator;
    private final StyleSceneRepository styleSceneRepository;
    private final StyleScenePersistenceHelper persistenceHelper;

    @Transactional(readOnly = true)
    public List<StyleSceneDto> listScenes(User user) {
        return styleSceneRepository.findByUserIdOrderByCreatedAtDesc(user.getId(), PageRequest.of(0, 40))
                .stream()
                .map(PhongcachService::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<StyleSceneDto> getQueue(User user, int limit) {
        int safeLimit = Math.max(1, Math.min(50, limit));
        return styleSceneRepository.findByUserIdOrderByCreatedAtDesc(user.getId(), PageRequest.of(0, safeLimit))
                .stream()
                .map(PhongcachService::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public StyleSceneDto getScene(User user, String sceneUuid) {
        StyleScene entity = styleSceneRepository.findBySceneUuidAndUserId(sceneUuid, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("StyleScene", "sceneUuid", sceneUuid));
        return toDto(entity);
    }

    public WorkspaceRunDto createSceneRun(User user, CreateStyleSceneRequest request) {
        MarketingFeatureConfig cfg = configService.getOrCreateConfig();
        if (Boolean.FALSE.equals(cfg.getPhongcachIsActive())) {
            throw new IllegalStateException("Tính năng Video Phong Cách hiện đang tạm bảo trì bởi Quản trị viên.");
        }
        BigDecimal cost = cfg.getPhongcachSceneCost() != null ? cfg.getPhongcachSceneCost() : new BigDecimal("50.00");

        int duration = request.getDuration() != null ? request.getDuration() : 8;
        String templateId = request.getTemplateId().trim();
        String templateName = request.getTemplateName() != null && !request.getTemplateName().isBlank()
                ? request.getTemplateName().trim()
                : "Phong cách #" + templateId;
        String cleanContent = request.getContent().trim();
        String extraPrompt = cfg.getPhongcachSystemPromptExtra();

        return workspaceRunService.startAsyncRun(user, "scene_write", "scn", cost, request, progress -> {
            progress.updateStage("writing", null);
            String sysPrompt = buildSceneWriterSystemPrompt(duration, extraPrompt);
            String userPrompt = buildSceneWriterUserPrompt(templateId, templateName, request.getTemplateBlurb(),
                    request.getTemplateGenre(), request.getTemplateTechniques(), cleanContent, duration);

            ScriptLlmClient.RawCompletionResult raw = llmHelper.completePhongcach(
                    sysPrompt,
                    userPrompt,
                    cleanContent,
                    "vi",
                    8192
            );

            String candidateHtml = validator.stripCodeFencesAndEnsureRuntime(raw.text(), duration);
            progress.updateStage("checking", candidateHtml);

            StyleSceneValidator.ValidationResult check = validator.validate(candidateHtml);
            if (!check.valid()) {
                progress.updateStage("fixing", candidateHtml);
                String fixPrompt = "Mã HTML hiện tại vi phạm các lỗi sau:\n- "
                        + String.join("\n- ", check.violations())
                        + "\n\nHãy sửa lại toàn bộ file HTML hợp lệ (không giải thích, trả về nguyên file HTML hoàn chỉnh):\n"
                        + candidateHtml;
                ScriptLlmClient.RawCompletionResult repaired = llmHelper.completePhongcach(
                        sysPrompt,
                        fixPrompt,
                        cleanContent,
                        "vi",
                        8192
                );
                candidateHtml = validator.stripCodeFencesAndEnsureRuntime(repaired.text(), duration);
                check = validator.validate(candidateHtml);
                if (!check.valid()) {
                    throw new IllegalStateException("Scene HTML không đạt kiểm tra sandbox: " + String.join("; ", check.violations()));
                }
            }

            progress.updateStage("saving", candidateHtml);
            String title = buildShortTitle(cleanContent, templateName);
            StyleScene saved = persistenceHelper.saveNewScene(
                    user.getId(),
                    templateId,
                    templateName,
                    title,
                    cleanContent,
                    duration,
                    Boolean.TRUE.equals(request.getMusic()),
                    Boolean.TRUE.equals(request.getSfx()),
                    request.getMusicTrackId(),
                    candidateHtml
            );
            return toDto(saved);
        });
    }

    public WorkspaceRunDto repairSceneRun(User user, String sceneUuid, String runtimeError) {
        MarketingFeatureConfig cfg = configService.getOrCreateConfig();
        if (Boolean.FALSE.equals(cfg.getPhongcachIsActive())) {
            throw new IllegalStateException("Tính năng Video Phong Cách hiện đang tạm bảo trì bởi Quản trị viên.");
        }
        StyleScene existing = styleSceneRepository.findBySceneUuidAndUserId(sceneUuid, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("StyleScene", "sceneUuid", sceneUuid));

        if (existing.getRepairsLeft() == null || existing.getRepairsLeft() <= 0) {
            throw new IllegalArgumentException("Cảnh này đã hết lượt sửa lỗi miễn phí bằng AI.");
        }

        final String oldHtml = existing.getHtmlCode();
        final int duration = existing.getDurationSeconds() != null ? existing.getDurationSeconds() : 8;
        final String extraPrompt = cfg.getPhongcachSystemPromptExtra();

        return workspaceRunService.startAsyncRun(user, "scene_repair", "rep", BigDecimal.ZERO,
                java.util.Map.of("sceneUuid", sceneUuid, "error", runtimeError != null ? runtimeError : ""),
                progress -> {
                    progress.updateStage("fixing", oldHtml);
                    String sysPrompt = buildSceneWriterSystemPrompt(duration, extraPrompt);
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

    static StyleSceneDto toDto(StyleScene s) {
        return StyleSceneDto.builder()
                .sceneUuid(s.getSceneUuid())
                .templateId(s.getTemplateId())
                .templateName(s.getTemplateName())
                .title(s.getTitle())
                .contentText(s.getContentText())
                .durationSeconds(s.getDurationSeconds())
                .musicEnabled(s.getMusicEnabled())
                .sfxEnabled(s.getSfxEnabled())
                .musicTrackId(s.getMusicTrackId())
                .htmlCode(s.getHtmlCode())
                .repairsLeft(s.getRepairsLeft())
                .exportedClipUrl(s.getExportedClipUrl())
                .status(s.getStatus())
                .createdAt(s.getCreatedAt())
                .build();
    }

    private static String buildShortTitle(String content, String fallback) {
        String oneLine = content.replaceAll("\\s+", " ").trim();
        if (oneLine.length() > 72) return oneLine.substring(0, 69) + "...";
        return oneLine.isBlank() ? fallback : oneLine;
    }

    public static String buildSceneWriterSystemPrompt(int duration, String extraDirective) {
        String base = """
                You are an expert Creative Technologist & Motion Graphics Director crafting deterministic 1080x1920 vertical HTML5 video scenes.
                Return ONLY a complete self-contained HTML5 document (`<!DOCTYPE html>...</html>`, NO markdown fences, NO explanations).

                MANDATORY TECHNICAL CONTRACT:
                1. Root container: `<div id="root" data-duration="%d" data-width="1080" data-height="1920" data-composition-id="main" style="position:relative;width:1080px;height:1920px;overflow:hidden;">`.
                2. In `<head>`, load ONLY self-hosted assets:
                   - `<link rel="stylesheet" href="/scene-runtime/fonts.css" />`
                   - `<script src="/scene-runtime/scene.js"></script>`
                   - `<script src="/scene-runtime/vendor/gsap.min.js"></script>`
                3. Every frame is controlled strictly by time `t` (in seconds, `0 <= t <= %d`) inside:
                   `window.VideoScene.define({ duration: %d, fps: 30, render: function(t) { ... } });`
                4. STRICT SANDBOX BAN:
                   - NEVER use external URLs (`http://` or `https://`), `<video>`, `<audio>`, `fetch`, `XMLHttpRequest`, `localStorage`, `cookie`, `Math.random()`, `Date.now()`, `performance.now()`.
                   - Use `var rand = window.VideoScene.rng(12345);` for deterministic particle/noise layouts!
                   - Use `window.VideoScene.clamp`, `lerp`, `smoothstep`, `easeOutCubic`, `easeInOutCubic` for silky choreographed motion driven purely by `t` (or a paused `gsap.timeline({ paused: true })` scrubbed via `tl.time(t)`!).
                5. Render rich layered visuals (Canvas2D particles/shaders, SVG geometric illustrations, bold kinetic typography in Vietnamese with crisp diacritics using `Be Vietnam Pro` / `Oswald` / `Montserrat` / `Playfair Display` stacks) faithfully capturing the selected visual style AND turning every sentence/number in the user's Vietnamese content into engaging beats across 0s -> %ds!
                """.formatted(duration, duration, duration, duration, duration);
        if (extraDirective != null && !extraDirective.isBlank()) {
            return base + "\nADDITIONAL CREATIVE DIRECTIVES:\n" + extraDirective.trim();
        }
        return base;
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
