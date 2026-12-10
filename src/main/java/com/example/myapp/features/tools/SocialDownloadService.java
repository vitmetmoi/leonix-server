package com.example.myapp.features.tools;

import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.tools.dto.FreeMediaToolsDtos.SocialFormatOption;
import com.example.myapp.features.tools.dto.FreeMediaToolsDtos.SocialResolveResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class SocialDownloadService {

    private static final Pattern META_TAG = Pattern.compile("<meta\\b([^>]+)>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR_RE = Pattern.compile(
            "([a-zA-Z0-9:_-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')",
            Pattern.CASE_INSENSITIVE
    );

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    @Value("${app.social.yt-dlp-path:}")
    private String configuredYtDlpPath;

    public String validateAndDetectPlatform(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập link video hoặc bài đăng.");
        }
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (Exception ex) {
            throw new IllegalArgumentException("Đường dẫn URL không hợp lệ.");
        }
        String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
        String host = uri.getHost() != null ? uri.getHost().toLowerCase(Locale.ROOT) : "";
        if ((!"https".equals(scheme) && !"http".equals(scheme)) || host.isBlank()) {
            throw new IllegalArgumentException("Chỉ hỗ trợ URL HTTP/HTTPS công khai.");
        }
        if (!FfmpegMediaService.isSafePublicHost(host)) {
            throw new IllegalArgumentException("Tên miền không hợp lệ hoặc bị từ chối vì lý do bảo mật.");
        }

        if (matchesDomain(host, "tiktok.com")) return "tiktok";
        if (matchesDomain(host, "douyin.com") || matchesDomain(host, "iesdouyin.com")) return "douyin";
        if (matchesDomain(host, "youtube.com") || matchesDomain(host, "youtu.be")) return "youtube";
        if (matchesDomain(host, "facebook.com") || matchesDomain(host, "fb.watch") || matchesDomain(host, "fb.com")) return "facebook";
        if (matchesDomain(host, "instagram.com")) return "instagram";
        if (matchesDomain(host, "x.com") || matchesDomain(host, "twitter.com")) return "x";

        throw new IllegalArgumentException("Chỉ hỗ trợ link từ TikTok, Douyin, YouTube, Facebook, Instagram hoặc X.");
    }

    public SocialResolveResponse resolve(String rawUrl) {
        String platform = validateAndDetectPlatform(rawUrl);
        String cleanUrl = rawUrl.trim();

        // Strategy 1: yt-dlp JSON dump if available on host
        SocialResolveResponse ytdlpRes = tryYtDlp(cleanUrl, platform);
        if (ytdlpRes != null) {
            return ytdlpRes;
        }

        // Strategy 2: Native Java public page HTML / og:video / JSON fallback
        SocialResolveResponse htmlRes = tryNativeHtmlExtraction(cleanUrl, platform);
        if (htmlRes != null) {
            return htmlRes;
        }

        throw new IllegalStateException(
                "Không trích xuất được link tải trực tiếp cho bài đăng " + platform.toUpperCase(Locale.ROOT)
                        + ". Nền tảng có thể yêu cầu đăng nhập hoặc máy chủ chưa cài `yt-dlp` (YT_DLP_PATH)."
        );
    }

    public URI validateProxyTarget(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalArgumentException("Thiếu URL video cần tải.");
        }
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (Exception ex) {
            throw new IllegalArgumentException("URL tải xuống không hợp lệ.");
        }
        String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
        String host = uri.getHost() != null ? uri.getHost().toLowerCase(Locale.ROOT) : "";
        if (!"https".equals(scheme) || !FfmpegMediaService.isSafePublicHost(host)) {
            throw new IllegalArgumentException("Chỉ hỗ trợ proxy link CDN HTTPS công khai an toàn.");
        }
        return uri;
    }

    private SocialResolveResponse tryYtDlp(String cleanUrl, String platform) {
        List<List<String>> candidates = new ArrayList<>();
        if (configuredYtDlpPath != null && !configuredYtDlpPath.isBlank()) {
            candidates.add(List.of(configuredYtDlpPath.trim(), "-J", "--no-playlist", "--no-warnings", "--", cleanUrl));
        }
        candidates.add(List.of("yt-dlp", "-J", "--no-playlist", "--no-warnings", "--", cleanUrl));
        candidates.add(List.of("python", "-m", "yt_dlp", "-J", "--no-playlist", "--no-warnings", "--", cleanUrl));

        for (List<String> cmd : candidates) {
            try {
                ProcessBuilder pb = new ProcessBuilder(cmd);
                pb.redirectErrorStream(true);
                Process p = pb.start();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                Thread t = new Thread(() -> {
                    try (InputStream is = p.getInputStream()) {
                        is.transferTo(out);
                    } catch (Exception ignored) {
                    }
                });
                t.setDaemon(true);
                t.start();

                if (!p.waitFor(28, TimeUnit.SECONDS)) {
                    p.destroyForcibly();
                    continue;
                }
                t.join(1500);
                if (p.exitValue() != 0) {
                    continue;
                }

                String stdout = out.toString(StandardCharsets.UTF_8);
                int braceIdx = stdout.indexOf('{');
                if (braceIdx < 0) continue;
                JsonNode root = objectMapper.readTree(stdout.substring(braceIdx));
                if (root == null || !root.isObject()) continue;

                String directUrl = root.path("url").asText("");
                List<SocialFormatOption> formats = new ArrayList<>();
                JsonNode fmts = root.path("formats");
                if (fmts.isArray()) {
                    for (JsonNode f : fmts) {
                        String u = f.path("url").asText("");
                        String ext = f.path("ext").asText("mp4");
                        String vcodec = f.path("vcodec").asText("none");
                        String acodec = f.path("acodec").asText("none");
                        if (u.startsWith("http") && !"none".equalsIgnoreCase(vcodec)) {
                            boolean hasAudio = !"none".equalsIgnoreCase(acodec);
                            int height = f.path("height").asInt(0);
                            String label = f.path("format_note").asText(height > 0 ? height + "p" : ext);
                            long size = f.has("filesize") && f.get("filesize").isNumber()
                                    ? f.get("filesize").asLong()
                                    : (f.has("filesize_approx") && f.get("filesize_approx").isNumber()
                                    ? f.get("filesize_approx").asLong() : 0L);
                            formats.add(SocialFormatOption.builder()
                                    .formatId(f.path("format_id").asText(""))
                                    .qualityLabel(label)
                                    .ext(ext)
                                    .fileSizeBytes(size > 0 ? size : null)
                                    .url(u)
                                    .hasAudio(hasAudio)
                                    .build());
                        }
                    }
                }
                if (directUrl.isBlank()) {
                    directUrl = formats.stream()
                            .filter(f -> "mp4".equalsIgnoreCase(f.getExt()) && f.isHasAudio())
                            .reduce((first, second) -> second)
                            .map(SocialFormatOption::getUrl)
                            .orElse(formats.isEmpty() ? "" : formats.get(formats.size() - 1).getUrl());
                }
                if (directUrl.isBlank()) continue;

                String title = root.path("title").asText("Video " + platform);
                return SocialResolveResponse.builder()
                        .platform(platform)
                        .originalUrl(cleanUrl)
                        .title(title)
                        .uploader(root.path("uploader").asText(""))
                        .thumbnailUrl(root.path("thumbnail").asText(""))
                        .durationSeconds(root.has("duration") && root.get("duration").isNumber()
                                ? root.get("duration").asDouble() : null)
                        .downloadUrl(directUrl)
                        .proxyDownloadUrl(buildProxyPath(directUrl, title))
                        .extractor("yt-dlp")
                        .formats(formats)
                        .build();
            } catch (Exception ex) {
                log.debug("yt-dlp command skipped: {}", ex.getMessage());
            }
        }
        return null;
    }

    private SocialResolveResponse tryNativeHtmlExtraction(String cleanUrl, String platform) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(HttpHeaders.USER_AGENT,
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36");
            headers.set(HttpHeaders.ACCEPT, "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
            ResponseEntity<String> resp = restTemplate.exchange(
                    URI.create(cleanUrl), HttpMethod.GET, new HttpEntity<>(headers), String.class
            );
            String html = resp.getBody();
            if (html == null || html.isBlank()) return null;

            Map<String, String> metas = extractMetaTags(html);
            String videoUrl = firstNonBlank(
                    metas.get("og:video:secure_url"),
                    metas.get("og:video:url"),
                    metas.get("og:video"),
                    metas.get("twitter:player:stream")
            );
            if (videoUrl == null || !videoUrl.startsWith("http")) {
                return null;
            }
            String title = firstNonBlank(metas.get("og:title"), metas.get("title"), "Video " + platform);
            String thumb = firstNonBlank(metas.get("og:image"), "");
            return SocialResolveResponse.builder()
                    .platform(platform)
                    .originalUrl(cleanUrl)
                    .title(title)
                    .thumbnailUrl(thumb)
                    .downloadUrl(videoUrl)
                    .proxyDownloadUrl(buildProxyPath(videoUrl, title))
                    .extractor("html-og")
                    .formats(List.of(SocialFormatOption.builder()
                            .formatId("og-default")
                            .qualityLabel("Mặc định (MP4)")
                            .ext("mp4")
                            .url(videoUrl)
                            .hasAudio(true)
                            .build()))
                    .build();
        } catch (Exception ex) {
            log.debug("HTML fallback social resolve failed for {}: {}", cleanUrl, ex.getMessage());
            return null;
        }
    }

    private static Map<String, String> extractMetaTags(String html) {
        Map<String, String> out = new LinkedHashMap<>();
        Matcher tagM = META_TAG.matcher(html);
        while (tagM.find()) {
            Matcher attrM = ATTR_RE.matcher(tagM.group(1));
            String key = null;
            String content = null;
            while (attrM.find()) {
                String k = attrM.group(1).toLowerCase(Locale.ROOT);
                String v = attrM.group(2) != null ? attrM.group(2) : attrM.group(3);
                if ("property".equals(k) || "name".equals(k)) key = v.toLowerCase(Locale.ROOT);
                else if ("content".equals(k)) content = v;
            }
            if (key != null && content != null && !out.containsKey(key)) {
                out.put(key, content);
            }
        }
        return out;
    }

    private static String buildProxyPath(String targetUrl, String title) {
        String safeName = (title != null ? title : "social-video")
                .replaceAll("[^a-zA-Z0-9_-]", "_")
                .replaceAll("_+", "_");
        if (safeName.length() > 40) safeName = safeName.substring(0, 40);
        return "/studio/tools/social/download?url="
                + URLEncoder.encode(targetUrl, StandardCharsets.UTF_8)
                + "&filename=" + URLEncoder.encode(safeName + ".mp4", StandardCharsets.UTF_8);
    }

    private static boolean matchesDomain(String host, String rootDomain) {
        return host.equals(rootDomain) || host.endsWith("." + rootDomain);
    }

    private static String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) return c.trim();
        }
        return null;
    }
}
