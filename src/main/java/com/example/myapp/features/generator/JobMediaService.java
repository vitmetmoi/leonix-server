package com.example.myapp.features.generator;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.io.IOException;
import java.util.Locale;
import java.util.UUID;

/**
 * Downloads a remote upstream output URL into the local media storage directory and
 * exposes it through the existing {@code /uploads/**} resource handler.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class JobMediaService {

    @Value("${app.upload.dir:uploads}")
    private String uploadDir;

    private final RestTemplate restTemplate;

    /**
     * Download {@code sourceUrl} into {@code uploads/media/} and return the public relative URL
     * (e.g. {@code /uploads/media/video_<uuid>.mp4}).
     *
     * <p>If the download fails the remote URL is returned unchanged so callers can still surface
     * a working result rather than losing the media entirely.</p>
     */
    public String downloadToLocal(String sourceUrl, String jobUuid, String serviceType) {
        if (sourceUrl == null || sourceUrl.isBlank()) {
            return null;
        }

        // Local / already-persisted URLs (relative or pointing at our own /uploads handler)
        // are not re-downloaded.
        if (!isRemoteUrl(sourceUrl)) {
            return sourceUrl;
        }

        try {
            String ext = extensionFor(sourceUrl, serviceType);
            String mediaSubDir = "media";
            Path targetDir = Paths.get(uploadDir, mediaSubDir).toAbsolutePath().normalize();
            Files.createDirectories(targetDir);

            String safeJobPart = (jobUuid == null ? "job" : jobUuid)
                    .replaceAll("[^a-zA-Z0-9_-]", "")
                    .substring(0, Math.min(16, (jobUuid == null ? "job" : jobUuid).length()));
            String fileName = UUID.randomUUID().toString().substring(0, 8) + "_" + safeJobPart + ext;
            Path target = targetDir.resolve(fileName);

            byte[] body = restTemplate.getForObject(URI.create(sourceUrl), byte[].class);
            if (body != null) {
                Files.write(target, body);
                log.info("Downloaded upstream media {} -> {}", sourceUrl, target);
                return "/uploads/" + mediaSubDir + "/" + fileName;
            }
        } catch (Exception ex) {
            log.warn("Failed to download upstream media {}, keeping remote URL: {}", sourceUrl, ex.getMessage());
        }
        return sourceUrl;
    }

    /**
     * Delete a locally persisted media file referenced by a relative {@code /uploads/...} URL.
     * Non-local URLs are ignored. Safe to call on a missing file.
     */
    public void deleteLocal(String outputMediaUrl) {
        if (outputMediaUrl == null || outputMediaUrl.isBlank()) {
            return;
        }
        String lower = outputMediaUrl.toLowerCase(Locale.ROOT);
        if (!(lower.startsWith("/uploads/") || lower.startsWith("/static/"))) {
            return;
        }
        // Only ever remove files under the local upload dir; never touch remote URLs.
        String relative = outputMediaUrl.startsWith("/") ? outputMediaUrl.substring(1) : outputMediaUrl;
        Path target = Paths.get(uploadDir).toAbsolutePath().normalize()
                .resolve(relative.replace("/uploads/", "").replace("/static/", "static/"));
        try {
            if (Files.exists(target)) {
                Files.delete(target);
                log.info("Deleted local media file: {}", target);
            }
        } catch (IOException e) {
            log.warn("Failed to delete local media file {}: {}", target, e.getMessage());
        }
    }

    private boolean isRemoteUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    private String extensionFor(String url, String serviceType) {
        String path = url;
        int query = path.indexOf('?');
        if (query >= 0) {
            path = path.substring(0, query);
        }
        int dot = path.lastIndexOf('.');
        if (dot >= 0 && dot < path.length() - 1) {
            String ext = path.substring(dot).toLowerCase(Locale.ROOT);
            if (ext.length() <= 6) {
                return ext;
            }
        }
        return "VOICE".equalsIgnoreCase(serviceType) ? ".mp3"
                : "IMAGE".equalsIgnoreCase(serviceType) ? ".png"
                : ".mp4";
    }
}
