package com.example.myapp.features.marketing;

import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.marketing.dto.PexelsSearchResponseDto;
import com.example.myapp.features.marketing.dto.PexelsVideoItemDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class MarketingMediaService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final long MAX_PROXY_BYTES = 110L * 1024L * 1024L;

    private final MarketingConfigService configService;
    private final RestTemplate restTemplate;

    public PexelsSearchResponseDto searchPexelsVideos(String query, int page) {
        return searchPexelsVideos(query, page, null);
    }

    public PexelsSearchResponseDto searchPexelsVideos(String query, int page, String overrideApiKey) {
        String cleanQuery = (query == null || query.isBlank()) ? "nature" : query.trim();
        int safePage = Math.max(1, page);
        String apiKey = (overrideApiKey != null && !overrideApiKey.isBlank())
                ? overrideApiKey.trim()
                : configService.resolvePexelsApiKey();

        if (apiKey.isBlank()) {
            return PexelsSearchResponseDto.builder()
                    .query(cleanQuery)
                    .page(safePage)
                    .apiKeyConfigured(false)
                    .hasMore(false)
                    .note("Chưa cấu hình PEXELS_API_KEY — bạn vẫn có thể tải video lên hoặc chọn từ Thư viện của mình.")
                    .videos(Collections.emptyList())
                    .build();
        }

        try {
            URI uri = UriComponentsBuilder.fromHttpUrl("https://api.pexels.com/videos/search")
                    .queryParam("query", cleanQuery)
                    .queryParam("orientation", "portrait")
                    .queryParam("per_page", 12)
                    .queryParam("page", safePage)
                    .build()
                    .toUri();

            HttpHeaders headers = new HttpHeaders();
            headers.set("Authorization", apiKey);
            headers.setAccept(List.of(MediaType.APPLICATION_JSON));

            ResponseEntity<String> resp = restTemplate.exchange(uri, HttpMethod.GET, new HttpEntity<>(headers), String.class);
            if (!resp.getStatusCode().is2xxSuccessful() || resp.getBody() == null) {
                throw new IllegalStateException("Pexels API HTTP " + resp.getStatusCode().value());
            }

            JsonNode root = MAPPER.readTree(resp.getBody());
            JsonNode videosNode = root.path("videos");
            List<PexelsVideoItemDto> items = new ArrayList<>();
            if (videosNode.isArray()) {
                for (JsonNode v : videosNode) {
                    String videoUrl = pickBestPortraitVideoUrl(v.path("video_files"));
                    if (videoUrl == null || videoUrl.isBlank()) continue;

                    String id = String.valueOf(v.path("id").asLong());
                    int duration = v.path("duration").asInt(8);
                    int width = v.path("width").asInt(1080);
                    int height = v.path("height").asInt(1920);
                    String author = v.path("user").path("name").asText("Pexels Creator");
                    String pexelsUrl = v.path("url").asText("https://www.pexels.com");
                    String image = v.path("image").asText("");
                    String proxyUrl = "/api/studio/media/proxy?url=" + java.net.URLEncoder.encode(videoUrl, java.nio.charset.StandardCharsets.UTF_8);

                    items.add(PexelsVideoItemDto.builder()
                            .id(id)
                            .duration(duration)
                            .width(width)
                            .height(height)
                            .author(author)
                            .pexelsUrl(pexelsUrl)
                            .thumbnailUrl(image)
                            .videoUrl(videoUrl)
                            .proxyVideoUrl(proxyUrl)
                            .build());
                }
            }

            boolean hasMore = root.hasNonNull("next_page") && !root.path("next_page").asText("").isBlank();
            return PexelsSearchResponseDto.builder()
                    .query(cleanQuery)
                    .page(safePage)
                    .apiKeyConfigured(true)
                    .hasMore(hasMore)
                    .videos(items)
                    .build();
        } catch (Exception ex) {
            log.warn("Pexels search failed for query '{}': {}", cleanQuery, ex.getMessage());
            return PexelsSearchResponseDto.builder()
                    .query(cleanQuery)
                    .page(safePage)
                    .apiKeyConfigured(true)
                    .hasMore(false)
                    .note("Không thể kết nối Pexels ngay lúc này: " + ex.getMessage())
                    .videos(Collections.emptyList())
                    .build();
        }
    }

    public ResponseEntity<byte[]> proxyAllowedMedia(String targetUrl) {
        if (targetUrl == null || targetUrl.isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        URI uri;
        try {
            uri = URI.create(targetUrl.trim());
        } catch (Exception ex) {
            return ResponseEntity.badRequest().build();
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (!"https".equals(scheme) || !isAllowedProxyHost(host) || !FfmpegMediaService.isSafePublicHost(host)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        try {
            ResponseEntity<byte[]> upstream = restTemplate.getForEntity(uri, byte[].class);
            byte[] bytes = upstream.getBody();
            if (!upstream.getStatusCode().is2xxSuccessful() || bytes == null || bytes.length > MAX_PROXY_BYTES) {
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY).build();
            }
            MediaType contentType = upstream.getHeaders().getContentType();
            if (contentType == null) {
                contentType = MediaType.APPLICATION_OCTET_STREAM;
            }
            return ResponseEntity.ok()
                    .contentType(contentType)
                    .cacheControl(CacheControl.maxAge(java.time.Duration.ofHours(12)))
                    .body(bytes);
        } catch (Exception ex) {
            log.warn("Media proxy failed for {}: {}", targetUrl, ex.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).build();
        }
    }

    static boolean isAllowedProxyHost(String lowerHost) {
        return lowerHost.endsWith(".pexels.com")
                || "pexels.com".equals(lowerHost)
                || lowerHost.endsWith(".cdninstagram.com")
                || lowerHost.endsWith(".fbcdn.net");
    }

    private static String pickBestPortraitVideoUrl(JsonNode filesNode) {
        if (filesNode == null || !filesNode.isArray()) return null;
        String fallback = null;
        String bestHd = null;
        int bestScore = -1;
        for (JsonNode file : filesNode) {
            String link = file.path("link").asText("");
            String type = file.path("file_type").asText("");
            if (link.isBlank() || (!type.isBlank() && !type.contains("mp4"))) continue;
            if (fallback == null) fallback = link;
            int h = file.path("height").asInt(0);
            int w = file.path("width").asInt(0);
            int score = (h >= w ? 10000 : 0) + Math.min(h, 1920);
            if (w <= 1280 && score > bestScore) {
                bestScore = score;
                bestHd = link;
            }
        }
        return bestHd != null ? bestHd : fallback;
    }
}
