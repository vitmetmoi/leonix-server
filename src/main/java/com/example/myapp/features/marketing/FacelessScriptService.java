package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.features.script.ScriptLlmClient;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class FacelessScriptService {

    private final MarketingConfigService configService;
    private final WorkspaceRunService workspaceRunService;
    private final MarketingLlmHelper llmHelper;

    public static String buildFacelessSystemPrompt(int maxChars, String extraDirective) {
        String base = """
                Bạn là biên kịch video ngắn Faceless (TikTok, Reels, Shorts) chuyên kể chuyện giữ chân người xem.
                Hãy viết một kịch bản lời thoại hoàn chỉnh bằng tiếng Việt tự nhiên, ngắt câu rõ ràng để đọc TTS, tổng độ dài không vượt quá %d ký tự.
                Trả về DUY NHẤT JSON object hợp lệ (không bọc ```):
                { "script": "Nội dung kịch bản lời kể..." }
                """.formatted(Math.max(500, maxChars));
        return (extraDirective == null || extraDirective.isBlank())
                ? base
                : base + "\nChỉ dẫn bổ sung từ Quản trị viên:\n" + extraDirective.trim();
    }

    public WorkspaceRunDto startScriptAssistRun(User user, String topic) {
        String cleanTopic = topic != null ? topic.trim() : "";
        if (cleanTopic.length() < 4) {
            throw new IllegalArgumentException("Vui lòng nhập chủ đề hoặc ý tưởng ít nhất 4 ký tự.");
        }

        MarketingFeatureConfig cfg = configService.getOrCreateConfig();
        if (Boolean.FALSE.equals(cfg.getFacelessIsActive())) {
            throw new IllegalArgumentException("Tính năng Faceless Video hiện đang tạm bảo trì bởi Quản trị viên.");
        }
        if (!Boolean.TRUE.equals(cfg.getFacelessAiAssistEnabled())) {
            throw new IllegalArgumentException("Trợ lý viết kịch bản AI cho Faceless hiện chưa được bật trong Admin.");
        }
        try {
            llmHelper.getFacelessLlmConfig(2048);
        } catch (IllegalStateException ex) {
            throw new IllegalArgumentException(ex.getMessage(), ex);
        }

        int maxChars = cfg.getFacelessMaxScriptChars() != null ? cfg.getFacelessMaxScriptChars() : 5000;
        BigDecimal cost = cfg.getFacelessScriptCost() != null ? cfg.getFacelessScriptCost() : new BigDecimal("100.00");
        String sys = buildFacelessSystemPrompt(maxChars, cfg.getFacelessPromptExtra());

        return workspaceRunService.startAsyncRun(user, "faceless_script", "fscr", cost, Map.of("topic", cleanTopic), progress -> {
            progress.updateStage("writing", null);
            String userMsg = "Viết kịch bản lời kể Faceless cho chủ đề sau:\n" + cleanTopic;
            ScriptLlmClient.RawCompletionResult raw = llmHelper.completeFaceless(sys, userMsg, cleanTopic, "vi", 2048);
            progress.updateStage("checking", raw.text());
            JsonNode root = llmHelper.parseJsonResult(raw.text());
            String script = root != null ? root.path("script").asText("").trim() : "";
            if (script.isBlank()) {
                script = raw.text() != null ? raw.text().trim() : "";
            }
            if (script.length() > maxChars) {
                script = script.substring(0, maxChars).trim();
            }
            return Map.of("script", script);
        });
    }
}
