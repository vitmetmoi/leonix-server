package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.generator.JobMediaService;
import com.example.myapp.features.marketing.dto.ThreadActionRequests;
import com.example.myapp.features.marketing.dto.ThreadPostDto;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.features.script.ScriptLlmClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.net.URI;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class ThreadImportService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int MAX_REPLIES = 50;

    private static final Pattern META_TAG_PATTERN = Pattern.compile("<meta\\b([^>]+)>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR_PATTERN = Pattern.compile(
            "([a-zA-Z0-9:_-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern THREADS_USER_URL_PATTERN = Pattern.compile(
            "threads\\.(?:com|net)/@([A-Za-z0-9._-]+)(?:/post/([A-Za-z0-9_-]+))?",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern SCRIPT_JSON_PATTERN = Pattern.compile(
            "<script[^>]+type=[\"']application/json[\"'][^>]*>([\\s\\S]*?)</script>",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern HTML_ENTITY_PATTERN = Pattern.compile("&(#x[0-9a-fA-F]+|#\\d+|amp|lt|gt|quot|apos|nbsp);");

    private final RestTemplate restTemplate;
    private final JobMediaService jobMediaService;
    private final MarketingConfigService configService;
    private final WorkspaceRunService workspaceRunService;
    private final MarketingLlmHelper llmHelper;
    private final FfmpegMediaService ffmpegMediaService;

    public ThreadPostDto importPublicThread(String rawUrl) {
        return importPublicThread(rawUrl, false);
    }

    public ThreadPostDto importPublicThread(String rawUrl, boolean bypassAdminFlags) {
        MarketingFeatureConfig cfg = configService != null ? configService.getOrCreateConfig() : null;
        if (!bypassAdminFlags && cfg != null) {
            if (Boolean.FALSE.equals(cfg.getThreadIsActive())) {
                throw new IllegalArgumentException("Tính năng Threads Video hiện đang tạm bảo trì bởi Quản trị viên.");
            }
            if (Boolean.FALSE.equals(cfg.getThreadImportEnabled())) {
                throw new IllegalArgumentException("Tính năng nhập link Threads tạm tắt — vui lòng dùng chế độ tự nhập nội dung bên dưới.");
            }
        }
        String cleanUrl = rawUrl != null ? rawUrl.trim() : "";
        URI uri;
        try {
            uri = URI.create(cleanUrl);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Đường dẫn Threads không hợp lệ.");
        }

        String host = uri.getHost() != null ? uri.getHost().toLowerCase(Locale.ROOT) : "";
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || !(host.equals("threads.com") || host.endsWith(".threads.com")
                || host.equals("threads.net") || host.endsWith(".threads.net"))
                || !FfmpegMediaService.isSafePublicHost(host)) {
            throw new IllegalArgumentException("Chỉ hỗ trợ link công khai từ threads.com hoặc threads.net.");
        }

        String urlUsername = "threads_user";
        Matcher urlMatcher = THREADS_USER_URL_PATTERN.matcher(cleanUrl);
        if (urlMatcher.find() && urlMatcher.group(1) != null && !urlMatcher.group(1).isBlank()) {
            urlUsername = urlMatcher.group(1);
        }

        List<String> warnings = new ArrayList<>();
        String html = "";
        try {
            HttpHeaders headers = buildBrowserLikeHeaders();
            ResponseEntity<String> resp = restTemplate.exchange(uri, HttpMethod.GET, new HttpEntity<>(headers), String.class);
            if (resp.getStatusCode().is2xxSuccessful() && resp.getBody() != null) {
                html = resp.getBody();
            }
        } catch (Exception ex) {
            log.warn("Failed fetching Threads HTML {}: {}", cleanUrl, ex.getMessage());
            warnings.add("Threads đang giới hạn truy cập tự động cho bài viết này. Bạn có thể mở mục 'Không có link? Tự viết nội dung' bên dưới.");
        }

        ThreadPostDto parsed = parseThreadsHtml(html, cleanUrl, urlUsername, warnings);
        if (parsed.getPost().getText() == null || parsed.getPost().getText().isBlank()) {
            parsed.getImportWarnings().add(
                    "Không đọc được nội dung bài viết từ Threads (có thể bài viết yêu cầu đăng nhập). Vui lòng dán nội dung vào Bước 2 hoặc dùng chế độ tự nhập."
            );
        }
        return parsed;
    }

    ThreadPostDto parseThreadsHtml(
            String html,
            String cleanUrl,
            String fallbackUsername,
            List<String> existingWarnings
    ) {
        List<String> warnings = new ArrayList<>(existingWarnings != null ? existingWarnings : List.of());
        String mainText = "";
        String mainUser = fallbackUsername != null && !fallbackUsername.isBlank() ? fallbackUsername : "threads_user";
        List<String> mainImages = new ArrayList<>();
        Integer likes = null;
        Integer repliesCount = null;
        Integer reposts = null;
        Integer quotes = null;
        Integer shares = null;
        List<ThreadPostDto.ReplyDto> replies = new ArrayList<>();

        if (html != null && !html.isBlank()) {
            Map<String, String> metas = extractMetaTags(html);
            String ogDesc = normalizeDisplayText(decodeHtmlEntities(
                    metas.getOrDefault("og:description", metas.getOrDefault("description", ""))
            ));
            String ogTitle = decodeHtmlEntities(metas.getOrDefault("og:title", ""));
            String ogImage = metas.getOrDefault("og:image", "");

            if (!ogTitle.isBlank()) {
                Matcher tm = Pattern.compile("@([A-Za-z0-9._-]+)").matcher(ogTitle);
                if (tm.find()) {
                    mainUser = tm.group(1);
                }
            }
            if (!ogDesc.isBlank()) {
                mainText = ogDesc;
            }
            if (ogImage.startsWith("https://")) {
                mainImages.add(cacheImageSafe(ogImage));
            }

            RelayExtractionResult relay = extractRelayThreadData(html, mainUser);
            if (relay.primaryPost() != null) {
                ExtractedThreadNode primary = relay.primaryPost();
                if (!primary.username().isBlank()) mainUser = primary.username();
                if (!primary.text().isBlank()) mainText = primary.text();
                if (!primary.images().isEmpty()) {
                    mainImages.clear();
                    for (String img : primary.images()) {
                        mainImages.add(cacheImageSafe(img));
                    }
                }
                likes = primary.likes();
                repliesCount = primary.repliesCount();
                reposts = primary.reposts();
                quotes = primary.quotes();
                shares = primary.shares();
            }

            for (int i = 0; i < relay.replies().size() && replies.size() < MAX_REPLIES; i++) {
                ExtractedThreadNode r = relay.replies().get(i);
                List<String> cachedReplyImgs = new ArrayList<>();
                for (String img : r.images()) {
                    cachedReplyImgs.add(cacheImageSafe(img));
                }
                String replyUser = !r.username().isBlank() ? r.username() : "reply_" + (i + 1);
                replies.add(ThreadPostDto.ReplyDto.builder()
                        .id("rep_" + (i + 1))
                        .username(replyUser)
                        .text(r.text())
                        .enabled(i < 3)
                        .isAuthorContinuation(replyUser.equalsIgnoreCase(mainUser) || r.authorContinuation())
                        .images(cachedReplyImgs)
                        .likes(r.likes())
                        .repliesCount(r.repliesCount())
                        .reposts(r.reposts())
                        .quotes(r.quotes())
                        .shares(r.shares())
                        .build());
            }
        }

        return ThreadPostDto.builder()
                .url(cleanUrl)
                .source("threads")
                .post(ThreadPostDto.OriginalPostDto.builder()
                        .username(mainUser)
                        .text(mainText)
                        .enabled(true)
                        .images(mainImages)
                        .likes(likes)
                        .repliesCount(repliesCount)
                        .reposts(reposts)
                        .quotes(quotes)
                        .shares(shares)
                        .build())
                .replies(replies)
                .importWarnings(warnings)
                .build();
    }

    public static String buildSpeechNormSystemPrompt(String extraDirective) {
        String base = """
                Bạn là chuyên gia biên tập lời thoại video ngắn tiếng Việt.
                Chuyển danh sách bài viết mạng xã hội dưới đây thành văn nói tự nhiên (bỏ link URL thừa, bỏ hashtag spam, giữ trọn ý nghĩa & con số).
                Trả về DUY NHẤT JSON: { "texts": ["đoạn 1...", "đoạn 2..."] } với ĐÚNG số phần tử như đầu vào.
                """;
        return (extraDirective == null || extraDirective.isBlank())
                ? base
                : base + "\nChỉ dẫn bổ sung từ Quản trị viên:\n" + extraDirective.trim();
    }

    public static String buildCaptionSystemPrompt(String extraDirective) {
        String base = """
                Bạn là Content Creator chuyên viết caption giữ chân người xem cho TikTok, Reels và Threads tại Việt Nam.
                Từ nội dung video bên dưới, viết 1 caption ngắn gọn cuốn hút (mở đầu gây tò mò + tóm tắt giá trị + câu hỏi mở kích thích bình luận) kèm 4-6 hashtag phù hợp.
                Trả về DUY NHẤT JSON object hợp lệ: { "caption": "nội dung caption và hashtags" }.
                """;
        return (extraDirective == null || extraDirective.isBlank())
                ? base
                : base + "\nChỉ dẫn bổ sung từ Quản trị viên:\n" + extraDirective.trim();
    }

    public List<String> normalizeSpeechTexts(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> cleanInput = texts.stream()
                .map(t -> t == null ? "" : t.trim())
                .toList();

        MarketingFeatureConfig cfg = configService != null ? configService.getOrCreateConfig() : null;
        if (cfg != null && Boolean.FALSE.equals(cfg.getThreadIsActive())) {
            throw new IllegalArgumentException("Tính năng Threads Video hiện đang tạm bảo trì bởi Quản trị viên.");
        }
        if (cfg != null && Boolean.FALSE.equals(cfg.getThreadSpeechNormLlmEnabled())) {
            return cleanInput.stream().map(ThreadImportService::basicSpeechNormalize).toList();
        }

        try {
            String sys = buildSpeechNormSystemPrompt(cfg != null ? cfg.getThreadPromptExtra() : null);
            String userMsg = MAPPER.writeValueAsString(Map.of("texts", cleanInput));
            ScriptLlmClient.RawCompletionResult raw = llmHelper.completeThread(
                    sys, userMsg, String.join(" ", cleanInput), "vi", 2048);
            JsonNode root = llmHelper.parseJsonResult(raw.text());
            if (root != null && root.path("texts").isArray() && root.path("texts").size() == cleanInput.size()) {
                List<String> out = new ArrayList<>();
                for (JsonNode n : root.path("texts")) {
                    out.add(n.asText(""));
                }
                return out;
            }
        } catch (Exception ex) {
            log.debug("LLM speech normalization fallback used: {}", ex.getMessage());
        }

        return cleanInput.stream().map(ThreadImportService::basicSpeechNormalize).toList();
    }

    public WorkspaceRunDto startCaptionRun(User user, List<String> texts) {
        List<String> clean = texts == null ? List.of() : texts.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();
        if (clean.isEmpty()) {
            throw new IllegalArgumentException("Cần ít nhất 1 đoạn nội dung để tạo caption bài đăng.");
        }

        MarketingFeatureConfig cfg = configService.getOrCreateConfig();
        if (Boolean.FALSE.equals(cfg.getThreadIsActive())) {
            throw new IllegalArgumentException("Tính năng Threads Video hiện đang tạm bảo trì bởi Quản trị viên.");
        }
        try {
            llmHelper.getThreadLlmConfig(1024);
        } catch (IllegalStateException ex) {
            throw new IllegalArgumentException(ex.getMessage(), ex);
        }

        BigDecimal cost = cfg.getThreadCaptionCost() != null ? cfg.getThreadCaptionCost() : new BigDecimal("233.00");
        String sys = buildCaptionSystemPrompt(cfg.getThreadPromptExtra());

        return workspaceRunService.startAsyncRun(user, "thread_caption", "tcap", cost, Map.of("texts", clean), progress -> {
            progress.updateStage("writing", null);
            String userMsg = "Nội dung các đoạn trong video:\n- " + String.join("\n- ", clean);
            ScriptLlmClient.RawCompletionResult raw = llmHelper.completeThread(sys, userMsg, String.join("\n", clean), "vi", 1024);
            progress.updateStage("checking", raw.text());
            JsonNode root = llmHelper.parseJsonResult(raw.text());
            String caption = root != null ? root.path("caption").asText("").trim() : "";
            if (caption.isBlank()) {
                caption = raw.text() != null ? raw.text().trim() : "";
            }
            return Map.of("caption", caption);
        });
    }

    public Map<String, String> renderShortVideoServer(ThreadActionRequests.RenderShortVideoRequest req) {
        MarketingFeatureConfig cfg = configService != null ? configService.getOrCreateConfig() : null;
        String stem = req.getOutputStem() != null ? req.getOutputStem().trim().toLowerCase(Locale.ROOT) : "";
        boolean isFaceless = stem.startsWith("faceless");
        if (cfg != null) {
            if (isFaceless && Boolean.FALSE.equals(cfg.getFacelessIsActive())) {
                throw new IllegalArgumentException("Tính năng Faceless Video hiện đang tạm bảo trì bởi Quản trị viên.");
            }
            if (!isFaceless && Boolean.FALSE.equals(cfg.getThreadIsActive())) {
                throw new IllegalArgumentException("Tính năng Threads Video hiện đang tạm bảo trì bởi Quản trị viên.");
            }
            if (isFaceless && Boolean.FALSE.equals(cfg.getFacelessServerRenderEnabled())) {
                throw new IllegalArgumentException("Xuất video FFmpeg phía máy chủ cho Faceless hiện đang tắt — vui lòng xuất trực tiếp trên trình duyệt.");
            }
        }
        double dur = req.getDurationSeconds() != null && req.getDurationSeconds() > 0 ? req.getDurationSeconds() : 8.0;
        double voiceVol = req.getVoiceVolume() != null ? req.getVoiceVolume() : 1.0;
        double bgmVol = req.getBgmVolume() != null ? req.getBgmVolume() : 0.20;
        FfmpegMediaService.MixOutcome outcome = ffmpegMediaService.renderShortVideo(
                req.getBackgroundVideoUrl(),
                req.getAudioUrls(),
                req.getMusicUrl(),
                req.getTrackId(),
                voiceVol,
                bgmVol,
                req.getSrtContent(),
                dur,
                req.getOutputStem()
        );
        if (!outcome.success()) {
            throw new IllegalArgumentException(outcome.errorMessage() != null ? outcome.errorMessage() : "Xuất video thất bại");
        }
        return Map.of("outputUrl", outcome.outputUrl());
    }

    private static HttpHeaders buildBrowserLikeHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.USER_AGENT,
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36");
        headers.set(HttpHeaders.ACCEPT, "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        headers.set(HttpHeaders.ACCEPT_LANGUAGE, "vi-VN,vi;q=0.9,en-US;q=0.8,en;q=0.7");
        headers.set("Sec-Fetch-Mode", "navigate");
        headers.set("Sec-Fetch-Site", "none");
        headers.set("Sec-Fetch-Dest", "document");
        headers.set("Upgrade-Insecure-Requests", "1");
        return headers;
    }

    private String cacheImageSafe(String remoteUrl) {
        try {
            return jobMediaService.downloadToLocal(remoteUrl, "threadimg", "IMAGE");
        } catch (Exception ex) {
            return remoteUrl;
        }
    }

    private static String basicSpeechNormalize(String text) {
        return text
                .replaceAll("https?://\\S+", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static Map<String, String> extractMetaTags(String html) {
        Map<String, String> out = new LinkedHashMap<>();
        Matcher tagMatcher = META_TAG_PATTERN.matcher(html);
        while (tagMatcher.find()) {
            String attrs = tagMatcher.group(1);
            String key = null;
            String val = null;
            Matcher am = ATTR_PATTERN.matcher(attrs);
            while (am.find()) {
                String attrName = am.group(1).toLowerCase(Locale.ROOT);
                String attrVal = am.group(2) != null ? am.group(2) : (am.group(3) != null ? am.group(3) : "");
                if ("property".equals(attrName) || "name".equals(attrName)) {
                    key = attrVal.toLowerCase(Locale.ROOT);
                } else if ("content".equals(attrName)) {
                    val = attrVal;
                }
            }
            if (key != null && val != null) {
                out.putIfAbsent(key, val);
            }
        }
        return out;
    }

    static String decodeHtmlEntities(String text) {
        if (text == null || text.isEmpty()) return "";
        Matcher m = HTML_ENTITY_PATTERN.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String token = m.group(1);
            String replacement = switch (token) {
                case "amp" -> "&";
                case "lt" -> "<";
                case "gt" -> ">";
                case "quot" -> "\"";
                case "apos" -> "'";
                case "nbsp" -> " ";
                default -> {
                    try {
                        int cp = token.startsWith("#x") || token.startsWith("#X")
                                ? Integer.parseInt(token.substring(2), 16)
                                : Integer.parseInt(token.substring(1));
                        yield Character.isValidCodePoint(cp) ? new String(Character.toChars(cp)) : m.group(0);
                    } catch (NumberFormatException ex) {
                        yield m.group(0);
                    }
                }
            };
            m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    static String normalizeDisplayText(String raw) {
        if (raw == null) return "";
        return raw.replace("\r\n", "\n").replace("\r", "\n").trim();
    }

    private record ExtractedThreadNode(
            String key,
            String username,
            String text,
            List<String> images,
            Integer likes,
            Integer repliesCount,
            Integer reposts,
            Integer quotes,
            Integer shares,
            boolean authorContinuation
    ) {}

    private record RelayExtractionResult(
            ExtractedThreadNode primaryPost,
            List<ExtractedThreadNode> replies
    ) {}

    private RelayExtractionResult extractRelayThreadData(String html, String targetAuthorFallback) {
        ExtractedThreadNode primary = null;
        List<ExtractedThreadNode> replies = new ArrayList<>();
        Set<String> seenKeys = new LinkedHashSet<>();

        Matcher m = SCRIPT_JSON_PATTERN.matcher(html);
        while (m.find()) {
            String rawJson = m.group(1);
            if (rawJson == null || rawJson.isBlank()) continue;

            boolean isTargetScript = rawJson.contains("BarcelonaPostPageTargetQueryRelayPreloader");
            boolean isDownwardScript = rawJson.contains("BarcelonaPostPageDownwardQueryRelayPreloader")
                    || rawJson.contains("direct_replies");
            boolean isUpwardScript = rawJson.contains("BarcelonaPostPageUpwardQueryRelayPreloader");
            boolean isRelatedScript = rawJson.contains("BarcelonaLoggedOutRelatedPosts")
                    || rawJson.contains("\"relatedPosts\"");

            // Never pull unrelated "relatedPosts" feed items into replies
            if (isRelatedScript && !isTargetScript && !isDownwardScript) {
                continue;
            }
            if (!isTargetScript && !isDownwardScript && !isUpwardScript
                    && !rawJson.contains("thread_items")) {
                continue;
            }

            try {
                JsonNode root = MAPPER.readTree(rawJson);
                List<JsonNode> resultDataNodes = new ArrayList<>();
                findDataObjects(root, resultDataNodes);

                for (JsonNode dataNode : resultDataNodes) {
                    if (isRelatedScript && dataNode.has("relatedPosts") && !dataNode.has("media")) {
                        continue;
                    }

                    JsonNode media = dataNode.get("media");
                    if (isTargetScript && media != null && media.isObject() && primary == null) {
                        ExtractedThreadNode candidate = extractMediaNode(media, targetAuthorFallback, false);
                        if (candidate != null) {
                            primary = candidate;
                            seenKeys.add(candidate.key());
                        }
                        // Also check same-thread author continuations inside containing_thread / thread_items
                        collectThreadItemsFromNode(media, replies, seenKeys,
                                primary != null ? primary.username() : targetAuthorFallback);
                    }

                    if (isDownwardScript || (media != null && media.path("text_post_app_info").has("direct_replies"))) {
                        JsonNode targetMedia = media != null ? media : dataNode;
                        String primaryAuthor = primary != null ? primary.username() : targetAuthorFallback;
                        collectDirectReplies(targetMedia, replies, seenKeys, primaryAuthor);
                    }

                    // Fallback for thread_items lists (skipping relatedPosts subtrees)
                    if (!isTargetScript && !isDownwardScript) {
                        List<ExtractedThreadNode> fallbackItems = new ArrayList<>();
                        collectThreadItemsFromNode(dataNode, fallbackItems, seenKeys, targetAuthorFallback);
                        for (ExtractedThreadNode item : fallbackItems) {
                            if (primary == null) {
                                primary = item;
                            } else {
                                replies.add(item);
                            }
                        }
                    }
                }
            } catch (Exception ex) {
                log.debug("Skipped unparseable Threads JSON block: {}", ex.getMessage());
            }
        }

        // If target preloader only yielded upward/thread_items, fall back cleanly to first reply if needed
        return new RelayExtractionResult(primary, replies);
    }

    private void findDataObjects(JsonNode node, List<JsonNode> out) {
        if (node == null) return;
        if (node.isObject()) {
            if (node.has("data") && node.get("data").isObject()) {
                out.add(node.get("data"));
            }
            node.fields().forEachRemaining(e -> findDataObjects(e.getValue(), out));
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                findDataObjects(child, out);
            }
        }
    }

    private void collectDirectReplies(
            JsonNode container,
            List<ExtractedThreadNode> replies,
            Set<String> seenKeys,
            String primaryAuthor
    ) {
        if (container == null || replies.size() >= MAX_REPLIES) return;
        JsonNode directReplies = container.path("text_post_app_info").path("direct_replies").path("edges");
        if (!directReplies.isArray()) {
            directReplies = container.path("direct_replies").path("edges");
        }
        if (!directReplies.isArray()) return;

        for (JsonNode edge : directReplies) {
            if (replies.size() >= MAX_REPLIES) break;
            JsonNode threadNode = edge.path("node");
            // Threads groups each reply thread under edge.node.posts.edges[].node OR thread_items[].post
            JsonNode postsEdges = threadNode.path("posts").path("edges");
            if (postsEdges.isArray()) {
                for (int i = 0; i < postsEdges.size() && replies.size() < MAX_REPLIES; i++) {
                    JsonNode postMedia = postsEdges.get(i).path("node");
                    ExtractedThreadNode extracted = extractMediaNode(postMedia, "", i > 0);
                    if (extracted != null && !extracted.text().isBlank() && seenKeys.add(extracted.key())) {
                        boolean isContinuation = extracted.authorContinuation()
                                || (primaryAuthor != null && !primaryAuthor.isBlank()
                                && extracted.username().equalsIgnoreCase(primaryAuthor));
                        replies.add(new ExtractedThreadNode(
                                extracted.key(),
                                extracted.username(),
                                extracted.text(),
                                extracted.images(),
                                extracted.likes(),
                                extracted.repliesCount(),
                                extracted.reposts(),
                                extracted.quotes(),
                                extracted.shares(),
                                isContinuation
                        ));
                    }
                }
            }
            collectThreadItemsFromNode(threadNode, replies, seenKeys, primaryAuthor);
        }
    }

    private void collectThreadItemsFromNode(
            JsonNode node,
            List<ExtractedThreadNode> out,
            Set<String> seenKeys,
            String primaryAuthor
    ) {
        if (node == null || out.size() >= MAX_REPLIES) return;
        if (node.isObject()) {
            if (node.has("relatedPosts") && !node.has("media")) {
                return;
            }
            if (node.has("thread_items") && node.get("thread_items").isArray()) {
                for (JsonNode ti : node.get("thread_items")) {
                    if (out.size() >= MAX_REPLIES) break;
                    JsonNode post = ti.has("post") ? ti.get("post") : ti;
                    ExtractedThreadNode extracted = extractMediaNode(post, "", false);
                    if (extracted != null && !extracted.text().isBlank() && seenKeys.add(extracted.key())) {
                        boolean isCont = primaryAuthor != null && !primaryAuthor.isBlank()
                                && extracted.username().equalsIgnoreCase(primaryAuthor);
                        out.add(new ExtractedThreadNode(
                                extracted.key(),
                                extracted.username(),
                                extracted.text(),
                                extracted.images(),
                                extracted.likes(),
                                extracted.repliesCount(),
                                extracted.reposts(),
                                extracted.quotes(),
                                extracted.shares(),
                                isCont
                        ));
                    }
                }
            }
            node.fields().forEachRemaining(e -> {
                if (!"relatedPosts".equals(e.getKey()) && !"direct_replies".equals(e.getKey())) {
                    collectThreadItemsFromNode(e.getValue(), out, seenKeys, primaryAuthor);
                }
            });
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                collectThreadItemsFromNode(child, out, seenKeys, primaryAuthor);
            }
        }
    }

    private ExtractedThreadNode extractMediaNode(JsonNode media, String fallbackUser, boolean authorContinuation) {
        if (media == null || !media.isObject()) return null;

        String username = media.path("user").path("username").asText("").trim();
        if (username.isBlank()) {
            String permalink = media.path("permalink").asText("");
            Matcher pm = THREADS_USER_URL_PATTERN.matcher(permalink);
            if (pm.find() && pm.group(1) != null) {
                username = pm.group(1);
            }
        }
        if (username.isBlank()) {
            username = fallbackUser != null ? fallbackUser : "";
        }

        String text = normalizeDisplayText(media.path("caption").path("text").asText(""));
        if (text.isBlank()) {
            text = extractTextFragments(media.path("text_post_app_info").path("text_fragments").path("fragments"));
        }

        String pk = media.path("pk").asText(media.path("id").asText(""));
        String key = !pk.isBlank() ? pk : (username + "::" + text);

        List<String> images = new ArrayList<>();
        JsonNode carousel = media.path("carousel_media");
        if (carousel.isArray() && !carousel.isEmpty()) {
            for (JsonNode slide : carousel) {
                String u = firstCandidateImageUrl(slide.path("image_versions2").path("candidates"));
                if (u != null && !images.contains(u)) images.add(u);
            }
        }
        if (images.isEmpty()) {
            String singleImg = firstCandidateImageUrl(media.path("image_versions2").path("candidates"));
            if (singleImg != null) images.add(singleImg);
        }

        JsonNode tpa = media.path("text_post_app_info");
        Integer likes = nullableInt(media, "like_count");
        Integer repliesCount = nullableInt(tpa, "direct_reply_count");
        Integer reposts = nullableInt(tpa, "repost_count");
        Integer quotes = nullableInt(tpa, "quote_count");
        Integer shares = nullableInt(tpa, "reshare_count");

        // Append quoted post snippet if original caption is empty
        if (text.isBlank()) {
            JsonNode quoted = tpa.path("share_info").path("quoted_post");
            if (quoted.isObject()) {
                text = normalizeDisplayText(quoted.path("caption").path("text").asText(""));
            }
        }

        if (text.isBlank() && images.isEmpty()) {
            return null;
        }

        return new ExtractedThreadNode(key, username, text, images, likes, repliesCount, reposts, quotes, shares, authorContinuation);
    }

    private static String extractTextFragments(JsonNode fragments) {
        if (!fragments.isArray()) return "";
        StringBuilder sb = new StringBuilder();
        for (JsonNode frag : fragments) {
            String pt = frag.path("plaintext").asText("");
            if (!pt.isEmpty()) {
                sb.append(pt);
            }
        }
        return normalizeDisplayText(sb.toString());
    }

    private static String firstCandidateImageUrl(JsonNode candidates) {
        if (!candidates.isArray() || candidates.isEmpty()) return null;
        String url = candidates.get(0).path("url").asText("");
        return url.startsWith("https://") ? url : null;
    }

    private static Integer nullableInt(JsonNode obj, String field) {
        if (obj == null || !obj.has(field) || obj.get(field).isNull()) return null;
        return obj.get(field).asInt();
    }
}
