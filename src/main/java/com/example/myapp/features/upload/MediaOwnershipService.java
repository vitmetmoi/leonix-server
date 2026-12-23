package com.example.myapp.features.upload;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.generator.AiJobRepository;
import com.example.myapp.features.library.MediaAssetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.Locale;

/** Authorizes local media paths before they are passed to FFmpeg. */
@Service
@RequiredArgsConstructor
public class MediaOwnershipService {

    private static final String UPLOADS_PREFIX = "/uploads/";
    private static final String API_UPLOADS_PREFIX = "/api/uploads/";

    private final PublicMediaUrlResolver urlResolver;
    private final MediaAssetRepository mediaAssetRepository;
    private final AiJobRepository aiJobRepository;

    public void requireReadable(User user, String rawUrl) {
        if (user == null || rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalArgumentException("Media URL is required");
        }
        if (!isLocalUpload(rawUrl)) {
            return;
        }
        String canonical = canonicalLocalPath(rawUrl);
        if (canonical == null) {
            throw new IllegalArgumentException("Invalid local media URL");
        }
        if (canonical.startsWith("/uploads/music/")) {
            return;
        }
        boolean ownedAsset = mediaAssetRepository.findUrlsByUserId(user.getId()).stream()
                .map(this::canonicalLocalPath)
                .anyMatch(canonical::equals);
        boolean ownedJob = aiJobRepository.findOutputMediaUrlsByUserId(user.getId()).stream()
                .map(this::canonicalLocalPath)
                .anyMatch(canonical::equals);
        if (!ownedAsset && !ownedJob) {
            throw new IllegalArgumentException("You do not have access to this media");
        }
    }

    private boolean isLocalUpload(String rawUrl) {
        String value = rawUrl.trim().toLowerCase(Locale.ROOT);
        return value.startsWith(UPLOADS_PREFIX)
                || value.startsWith(API_UPLOADS_PREFIX)
                || (value.startsWith("http://") || value.startsWith("https://"))
                && urlResolver.resolveLocalUploadPath(rawUrl) != null;
    }

    String canonicalLocalPath(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) return null;
        String value = rawUrl.trim();
        try {
            URI uri = URI.create(value);
            String path = uri.getPath();
            if (path == null) return null;
            String lower = path.toLowerCase(Locale.ROOT);
            if (lower.startsWith(API_UPLOADS_PREFIX)) {
                path = path.substring("/api".length());
            }
            if (!path.startsWith(UPLOADS_PREFIX)) return null;
            return urlResolver.resolveLocalUploadPath(path) != null
                    ? path.replace('\\', '/').replaceAll("/+$", "")
                    : null;
        } catch (Exception ex) {
            return null;
        }
    }
}
