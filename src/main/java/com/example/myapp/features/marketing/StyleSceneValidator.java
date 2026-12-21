package com.example.myapp.features.marketing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Enforces sandbox & determinism constraints on generated HTML5 1080x1920 scenes.
 */
@Component
public class StyleSceneValidator {

    private static final int MAX_HTML_LENGTH = 120_000;
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern EXTERNAL_URL_PATTERN = Pattern.compile("https?://[^\\s\"'<>)]+", Pattern.CASE_INSENSITIVE);

    public record ValidationResult(boolean valid, List<String> violations) {}

    public ValidationResult validate(String html) {
        List<String> violations = new ArrayList<>();
        if (html == null || html.isBlank()) {
            violations.add("Mã HTML cảnh trống.");
            return new ValidationResult(false, violations);
        }
        if (html.length() > MAX_HTML_LENGTH) {
            violations.add("Mã HTML vượt quá giới hạn 120.000 ký tự.");
        }

        String lower = html.toLowerCase(Locale.ROOT);
        if (!lower.contains("id=\"root\"") && !lower.contains("id='root'")) {
            violations.add("Thiếu phần tử #root cho khung hình 1080x1920.");
        }
        if (!lower.contains("videoscene.define")) {
            violations.add("Thiếu lệnh khởi tạo VideoScene.define({ duration, fps, render(t) }).");
        }
        if (!lower.contains("/scene-runtime/scene.js")) {
            violations.add("Thiếu script runtime bắt buộc /scene-runtime/scene.js.");
        }

        // Check forbidden APIs
        checkForbiddenToken(html, violations, "Math.random", "Cấm dùng Math.random() — hãy dùng VideoScene.rng(seed) để khung hình đồng nhất.");
        checkForbiddenToken(html, violations, "Date.now", "Cấm dùng Date.now() — mọi chuyển động phải phụ thuộc vào tham số thời gian t trong render(t).");
        checkForbiddenToken(html, violations, "performance.now", "Cấm dùng performance.now() — chỉ dùng t.");
        checkForbiddenToken(html, violations, "fetch(", "Cấm gọi fetch() ra ngoài sandbox.");
        checkForbiddenToken(html, violations, "XMLHttpRequest", "Cấm gọi XMLHttpRequest.");
        checkForbiddenToken(html, violations, "localStorage", "Cấm truy cập localStorage.");
        checkForbiddenToken(html, violations, "sessionStorage", "Cấm truy cập sessionStorage.");
        checkForbiddenToken(html, violations, "document.cookie", "Cấm đọc document.cookie.");
        checkForbiddenToken(html, violations, "<video", "Cấm nhúng thẻ <video> trong scene.");
        checkForbiddenToken(html, violations, "<audio", "Cấm nhúng thẻ <audio> trong scene (âm thanh do Studio mixer đảm nhận).");
        checkForbiddenToken(html, violations, "eval(", "Cấm dùng eval().");
        checkForbiddenToken(html, violations, "new Function", "Cấm dùng new Function.");

        Matcher urlMatcher = EXTERNAL_URL_PATTERN.matcher(html);
        while (urlMatcher.find()) {
            String url = urlMatcher.group();
            String uLower = url.toLowerCase(Locale.ROOT);
            // Allow standard W3C XML namespaces only (svg / xhtml)
            if (uLower.startsWith("http://www.w3.org/")) {
                continue;
            }
            violations.add("Không được nhúng URL bên ngoài sandbox: " + url);
            break;
        }

        return new ValidationResult(violations.isEmpty(), violations);
    }

    private static void checkForbiddenToken(String raw, List<String> violations, String token, String msg) {
        if (raw.toLowerCase(Locale.ROOT).contains(token.toLowerCase(Locale.ROOT))) {
            violations.add(msg);
        }
    }

    public String stripCodeFencesAndEnsureRuntime(String rawHtml, int duration) {
        if (rawHtml == null) return "";
        String clean = rawHtml.trim();
        if (clean.startsWith("```")) {
            int firstNl = clean.indexOf('\n');
            if (firstNl > 0) clean = clean.substring(firstNl + 1);
            if (clean.endsWith("```")) clean = clean.substring(0, clean.length() - 3);
            clean = clean.trim();
        }
        // Unwrap JSON object if upstream wrapped HTML inside {"html": "..."} / {"content": "..."}
        if (clean.startsWith("{")) {
            try {
                JsonNode root = MAPPER.readTree(clean);
                for (String key : List.of("html", "htmlCode", "code", "content", "output")) {
                    String candidate = root.path(key).asText("");
                    if (!candidate.isBlank() && (candidate.toLowerCase(Locale.ROOT).contains("<html")
                            || candidate.toLowerCase(Locale.ROOT).contains("<!doctype"))) {
                        clean = candidate.trim();
                        break;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        int docIdx = clean.toLowerCase(Locale.ROOT).indexOf("<!doctype");
        if (docIdx >= 0) {
            if (docIdx > 0) {
                clean = clean.substring(docIdx);
            }
        } else {
            int htmlIdx = clean.toLowerCase(Locale.ROOT).indexOf("<html");
            if (htmlIdx > 0) clean = clean.substring(htmlIdx);
        }

        // Normalize vendor paths to self-hosted /scene-runtime/ paths
        clean = clean.replace("./lib/runtime/scene.js", "/scene-runtime/scene.js")
                .replace("lib/runtime/scene.js", "/scene-runtime/scene.js")
                .replace("./lib/vendor/gsap.min.js", "/scene-runtime/vendor/gsap.min.js")
                .replace("./vendor/gsap.min.js", "/scene-runtime/vendor/gsap.min.js")
                .replace("lib/vendor/gsap.min.js", "/scene-runtime/vendor/gsap.min.js")
                .replace("./lib/vendor/three.module.js", "/scene-runtime/vendor/three.module.js")
                .replace("./vendor/three.module.js", "/scene-runtime/vendor/three.module.js")
                .replace("lib/vendor/three.module.js", "/scene-runtime/vendor/three.module.js")
                .replace("./three.module.js", "/scene-runtime/vendor/three.module.js")
                .replace("./lib/vendor/three.core.js", "/scene-runtime/vendor/three.core.js")
                .replace("./vendor/three.core.js", "/scene-runtime/vendor/three.core.js")
                .replace("./lib/fonts/fonts.css", "/scene-runtime/fonts.css")
                .replaceAll("from 'three'", "from '/scene-runtime/vendor/three.module.js'")
                .replaceAll("from \"three\"", "from '/scene-runtime/vendor/three.module.js'");

        // Ensure #root data attributes if omitted slightly
        if (!clean.contains("/scene-runtime/scene.js") && clean.contains("</head>")) {
            clean = clean.replace("</head>",
                    "  <link rel=\"stylesheet\" href=\"/scene-runtime/fonts.css\" />\n"
                            + "  <script src=\"/scene-runtime/scene.js\"></script>\n"
                            + "  <script src=\"/scene-runtime/vendor/gsap.min.js\"></script>\n</head>");
        }
        if (!clean.contains("data-duration") && clean.contains("id=\"root\"")) {
            clean = clean.replace("id=\"root\"",
                    "id=\"root\" data-duration=\"" + duration + "\" data-width=\"1080\" data-height=\"1920\" data-composition-id=\"main\"");
        }
        return clean;
    }
}
