package com.example.myapp.features.tools;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.tools.dto.FreeMediaToolsDtos.*;
import com.example.myapp.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/studio/tools")
@RequiredArgsConstructor
public class FreeMediaToolsController {

    private static final long MAX_METADATA_VIDEO_BYTES = 200L * 1024 * 1024;
    private static final long MAX_ENHANCE_VIDEO_BYTES = 512L * 1024 * 1024;

    private final AuthService authService;
    private final FfmpegMediaService ffmpegMediaService;
    private final FreeMediaToolsService freeMediaToolsService;
    private final SocialDownloadService socialDownloadService;
    private final RestTemplate restTemplate;

    @PostMapping(value = "/metadata/video", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<StreamingResponseBody> cleanVideoMetadata(
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String description,
            @RequestParam(required = false) String keywords,
            @RequestParam(required = false) String artist,
            @RequestParam(required = false) String copyright,
            @RequestParam(required = false) String licenseUrl,
            @RequestParam(defaultValue = "false") boolean stripH264Sei
    ) throws IOException {
        authService.getCurrentUser();
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng chọn file video.");
        }
        if (file.getSize() > MAX_METADATA_VIDEO_BYTES) {
            throw new IllegalArgumentException("Video vượt quá giới hạn tối đa 200MB.");
        }

        String orig = file.getOriginalFilename() != null ? file.getOriginalFilename() : "video.mp4";
        String ext = getSafeVideoExt(orig);
        Path tempDir = Files.createTempDirectory("leonix-meta-");
        Path src = tempDir.resolve("input." + ext);
        Path dst = tempDir.resolve("cleaned." + ext);
        file.transferTo(src);

        Map<String, String> meta = new LinkedHashMap<>();
        putIfPresent(meta, "title", title);
        putIfPresent(meta, "description", description);
        putIfPresent(meta, "comment", keywords);
        putIfPresent(meta, "artist", artist);
        putIfPresent(meta, "copyright", copyright);
        putIfPresent(meta, "license", licenseUrl);

        FfmpegMediaService.MixOutcome res = ffmpegMediaService.cleanAndRewriteVideoMetadata(src, dst, meta, stripH264Sei);
        if (!res.success() || !Files.isRegularFile(dst)) {
            cleanupTempDir(tempDir);
            throw new IllegalStateException(res.errorMessage() != null ? res.errorMessage() : "Xoá metadata video thất bại.");
        }

        return streamTempFileAndCleanup(tempDir, dst, "clean_" + orig, MediaType.APPLICATION_OCTET_STREAM);
    }

    @PostMapping(value = "/enhance/video", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<StreamingResponseBody> enhanceVideo(
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "2") int scaleFactor,
            @RequestParam(defaultValue = "medium") String sharpness
    ) throws IOException {
        authService.getCurrentUser();
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng chọn video cần tăng chất lượng.");
        }
        if (file.getSize() > MAX_ENHANCE_VIDEO_BYTES) {
            throw new IllegalArgumentException("Video vượt quá giới hạn 512MB.");
        }

        String orig = file.getOriginalFilename() != null ? file.getOriginalFilename() : "video.mp4";
        String ext = getSafeVideoExt(orig);
        Path tempDir = Files.createTempDirectory("leonix-enh-");
        Path src = tempDir.resolve("input." + ext);
        Path dst = tempDir.resolve("enhanced.mp4");
        file.transferTo(src);

        FfmpegMediaService.MixOutcome res = ffmpegMediaService.enhanceVideoFile(src, dst, scaleFactor, sharpness);
        if (!res.success() || !Files.isRegularFile(dst)) {
            cleanupTempDir(tempDir);
            throw new IllegalStateException(res.errorMessage() != null ? res.errorMessage() : "Nâng chất lượng video thất bại.");
        }

        String downloadName = orig.replaceAll("\\.[^.]+$", "") + "_enhanced.mp4";
        return streamTempFileAndCleanup(tempDir, dst, downloadName, MediaType.parseMediaType("video/mp4"));
    }

    @PostMapping("/stitch")
    public ResponseEntity<ApiResponse<StitchResponse>> stitch(@RequestBody StitchRequest request) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                "Ghép video hoàn tất",
                freeMediaToolsService.stitchVideos(user, request)
        ));
    }

    @PostMapping("/social/resolve")
    public ResponseEntity<ApiResponse<SocialResolveResponse>> resolveSocial(
            @RequestBody SocialResolveRequest request
    ) {
        authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                socialDownloadService.resolve(request != null ? request.getUrl() : null)
        ));
    }

    @GetMapping("/social/download")
    public ResponseEntity<StreamingResponseBody> proxySocialDownload(
            @RequestParam String url,
            @RequestParam(defaultValue = "social-video.mp4") String filename
    ) {
        URI target = socialDownloadService.validateProxyTarget(url);
        String safeFile = filename.replaceAll("[^a-zA-Z0-9._-]", "_");

        StreamingResponseBody body = outputStream -> restTemplate.execute(
                target,
                HttpMethod.GET,
                req -> req.getHeaders().set(HttpHeaders.USER_AGENT,
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"),
                clientResp -> {
                    try (InputStream in = clientResp.getBody()) {
                        in.transferTo(outputStream);
                    }
                    return null;
                }
        );

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        headers.setContentDisposition(ContentDisposition.attachment().filename(safeFile).build());
        return new ResponseEntity<>(body, headers, HttpStatus.OK);
    }

    private static void putIfPresent(Map<String, String> map, String key, String val) {
        if (val != null && !val.isBlank()) {
            map.put(key, val.trim());
        }
    }

    private static String getSafeVideoExt(String filename) {
        String lower = filename.toLowerCase();
        if (lower.endsWith(".mov")) return "mov";
        if (lower.endsWith(".webm")) return "webm";
        return "mp4";
    }

    private static ResponseEntity<StreamingResponseBody> streamTempFileAndCleanup(
            Path tempDir,
            Path dstFile,
            String filename,
            MediaType contentType
    ) throws IOException {
        long size = Files.size(dstFile);
        StreamingResponseBody body = output -> {
            try (InputStream in = Files.newInputStream(dstFile)) {
                in.transferTo(output);
                output.flush();
            } finally {
                cleanupTempDir(tempDir);
            }
        };
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(contentType);
        headers.setContentLength(size);
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
        return new ResponseEntity<>(body, headers, HttpStatus.OK);
    }

    private static void cleanupTempDir(Path tempDir) {
        try (var walk = Files.walk(tempDir)) {
            walk.sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }
}
