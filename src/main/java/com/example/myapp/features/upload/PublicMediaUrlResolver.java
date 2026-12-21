package com.example.myapp.features.upload;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.net.InetAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Resolves stored relative upload paths (such as {@code /api/uploads/...} or
 * {@code /uploads/media/...}) into full externally-reachable HTTP(S) URLs using either
 * {@code app.public-base-url} or the active HTTP request's forwarded origin.
 * Also maps local upload URLs safely back to files inside {@code app.upload.dir}.
 */
@Component
@Slf4j
public class PublicMediaUrlResolver {

    private static final long MAX_UPSTREAM_UPLOAD_BYTES = 8L * 1024L * 1024L;
    private static final Set<String> UPSTREAM_IMAGE_EXTENSIONS = Set.of(
            "jpg", "jpeg", "png", "webp", "gif"
    );

    private final String publicBaseUrl;
    private final String contextPath;
    private final String uploadDir;

    @Autowired
    public PublicMediaUrlResolver(
            @Value("${app.public-base-url:}") String publicBaseUrl,
            @Value("${server.servlet.context-path:/api}") String contextPath,
            @Value("${app.upload.dir:uploads}") String uploadDir
    ) {
        this.publicBaseUrl = publicBaseUrl != null ? publicBaseUrl.trim() : "";
        this.contextPath = normalizeContextPath(contextPath);
        this.uploadDir = (uploadDir != null && !uploadDir.isBlank()) ? uploadDir.trim() : "uploads";
    }

    /**
     * Convert a relative upload/media path to a full URL if a base URL or active HTTP request
     * is available. Already-absolute public URLs and data URIs are preserved unchanged.
     * Localhost/private absolute upload URLs are upgraded when a public {@code app.public-base-url}
     * is explicitly configured.
     */
    public String toPublicUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return rawUrl;
        }
        String trimmed = rawUrl.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("data:") || lower.startsWith("blob:")) {
            return trimmed;
        }

        OriginAndContext target = resolveOriginAndContext();

        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            try {
                URI uri = URI.create(trimmed);
                if (isProbablyPublicHost(uri.getHost())) {
                    return trimmed;
                }
                // Upgrade localhost/private upload URLs when an explicit public domain is available
                if (target != null && isProbablyPublicHost(target.host()) && resolveLocalUploadPath(trimmed) != null) {
                    String pathWithQuery = extractRelativeUploadPathWithQuery(uri);
                    if (pathWithQuery != null) {
                        return combineOriginAndPath(target.origin(), target.contextPath(), pathWithQuery);
                    }
                }
            } catch (Exception ignored) {
            }
            return trimmed;
        }

        if (target == null) {
            return trimmed;
        }
        return combineOriginAndPath(target.origin(), target.contextPath(), trimmed);
    }

    public List<String> toPublicUrls(List<String> rawUrls) {
        if (rawUrls == null || rawUrls.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>(rawUrls.size());
        for (String item : rawUrls) {
            if (item == null || item.isBlank()) {
                continue;
            }
            out.add(toPublicUrl(item));
        }
        return out;
    }

    /**
     * Checks whether a URL is already an HTTP(S) URL targeting a publicly routable host.
     */
    public boolean isPublicHttpUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return false;
        }
        String trimmed = rawUrl.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return false;
        }
        try {
            URI uri = URI.create(trimmed);
            return isProbablyPublicHost(uri.getHost());
        } catch (Exception ex) {
            return false;
        }
    }

    /**
     * Resolves a local {@code /uploads/...}, {@code /api/uploads/...}, {@code uploads/...} path
     * (or an HTTP URL containing {@code /uploads/...}) safely inside {@code app.upload.dir}.
     */
    public Path resolveLocalUploadPath(String urlOrPath) {
        if (urlOrPath == null || urlOrPath.isBlank()) {
            return null;
        }
        String trimmed = urlOrPath.trim();
        String relative;

        int uploadsIdx = trimmed.indexOf("/uploads/");
        if (uploadsIdx >= 0) {
            relative = trimmed.substring(uploadsIdx + "/uploads/".length());
        } else if (trimmed.startsWith("uploads/")) {
            relative = trimmed.substring("uploads/".length());
        } else {
            return null;
        }

        int queryIdx = relative.indexOf('?');
        if (queryIdx >= 0) {
            relative = relative.substring(0, queryIdx);
        }
        int fragmentIdx = relative.indexOf('#');
        if (fragmentIdx >= 0) {
            relative = relative.substring(0, fragmentIdx);
        }
        if (relative.isBlank()) {
            return null;
        }

        Path root = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path resolved = root.resolve(relative).normalize();
        if (!resolved.startsWith(root)) {
            return null;
        }
        return resolved;
    }

    /**
     * Checks whether a local file exists and satisfies standard upstream image-upload constraints
     * (JPEG/PNG/WebP/GIF, non-empty, <= 8 MiB).
     */
    public boolean isStageableImageFile(Path filePath) {
        if (filePath == null || !Files.isRegularFile(filePath)) {
            return false;
        }
        try {
            long size = Files.size(filePath);
            if (size <= 0 || size > MAX_UPSTREAM_UPLOAD_BYTES) {
                return false;
            }
        } catch (Exception ex) {
            return false;
        }
        String name = filePath.getFileName().toString().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return false;
        }
        String ext = name.substring(dot + 1);
        return UPSTREAM_IMAGE_EXTENSIONS.contains(ext);
    }

    /**
     * Distinguishes localhost / private / single-label Docker service hosts from public domains
     * without failing when running unit tests offline without DNS.
     */
    public static boolean isProbablyPublicHost(String host) {
        if (host == null || host.isBlank()) {
            return false;
        }
        String lower = host.trim().toLowerCase(Locale.ROOT);
        if (lower.equals("localhost")
                || lower.endsWith(".local")
                || lower.endsWith(".internal")
                || lower.endsWith(".localhost")
                || !lower.contains(".")) {
            return false;
        }
        if (isPrivateIpv4Literal(lower) || lower.equals("::1") || lower.startsWith("fe80:") || lower.startsWith("fc") || lower.startsWith("fd")) {
            return false;
        }
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            for (InetAddress addr : addresses) {
                if (addr.isAnyLocalAddress()
                        || addr.isLoopbackAddress()
                        || addr.isLinkLocalAddress()
                        || addr.isSiteLocalAddress()
                        || addr.isMulticastAddress()) {
                    return false;
                }
            }
            return addresses.length > 0;
        } catch (Exception offlineOrUnresolvable) {
            // Keep multi-label external hostnames usable when tests run offline without DNS,
            // while localhost / private IPs / single-label names were already rejected above.
            return lower.indexOf('.') > 0;
        }
    }

    private OriginAndContext resolveOriginAndContext() {
        if (!publicBaseUrl.isBlank()) {
            try {
                String normalized = stripTrailingSlashes(publicBaseUrl);
                URI uri = URI.create(normalized);
                if (uri.getScheme() != null && uri.getHost() != null) {
                    int port = uri.getPort();
                    boolean defaultPort = ("http".equalsIgnoreCase(uri.getScheme()) && port == 80)
                            || ("https".equalsIgnoreCase(uri.getScheme()) && port == 443)
                            || port < 0;
                    String origin = uri.getScheme().toLowerCase(Locale.ROOT) + "://" + uri.getHost()
                            + (defaultPort ? "" : ":" + port);
                    String basePath = normalizeContextPath(uri.getPath());
                    String effectiveCtx = basePath.isEmpty() ? this.contextPath : basePath;
                    return new OriginAndContext(origin, uri.getHost(), effectiveCtx);
                }
            } catch (Exception ex) {
                log.warn("Invalid app.public-base-url '{}': {}", publicBaseUrl, ex.getMessage());
            }
        }

        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes servletAttrs) {
            HttpServletRequest req = servletAttrs.getRequest();
            String scheme = req.getScheme();
            String host = req.getServerName();
            if (scheme != null && !scheme.isBlank() && host != null && !host.isBlank()) {
                int port = req.getServerPort();
                boolean defaultPort = ("http".equalsIgnoreCase(scheme) && port == 80)
                        || ("https".equalsIgnoreCase(scheme) && port == 443)
                        || port <= 0;
                String origin = scheme.toLowerCase(Locale.ROOT) + "://" + host
                        + (defaultPort ? "" : ":" + port);
                String reqCtx = normalizeContextPath(req.getContextPath());
                String effectiveCtx = reqCtx.isEmpty() ? this.contextPath : reqCtx;
                return new OriginAndContext(origin, host, effectiveCtx);
            }
        }
        return null;
    }

    private String combineOriginAndPath(String origin, String ctx, String rawPath) {
        String p = rawPath.startsWith("/") ? rawPath : "/" + rawPath;
        if (!ctx.isEmpty()) {
            if (p.equals(ctx) || p.startsWith(ctx + "/")) {
                return origin + p;
            }
            return origin + ctx + p;
        }
        return origin + p;
    }

    private String extractRelativeUploadPathWithQuery(URI uri) {
        String path = uri.getRawPath();
        if (path == null) {
            return null;
        }
        int idx = path.indexOf("/uploads/");
        if (idx < 0) {
            return null;
        }
        String tail = path.substring(idx);
        String q = uri.getRawQuery();
        return (q != null && !q.isBlank()) ? tail + "?" + q : tail;
    }

    private static String normalizeContextPath(String raw) {
        if (raw == null || raw.isBlank() || "/".equals(raw.trim())) {
            return "";
        }
        String s = stripTrailingSlashes(raw.trim());
        return s.startsWith("/") ? s : "/" + s;
    }

    private static String stripTrailingSlashes(String s) {
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '/') {
            end--;
        }
        return s.substring(0, end);
    }

    private static boolean isPrivateIpv4Literal(String host) {
        String[] parts = host.split("\\.");
        if (parts.length != 4) {
            return false;
        }
        int[] octets = new int[4];
        for (int i = 0; i < 4; i++) {
            try {
                octets[i] = Integer.parseInt(parts[i]);
                if (octets[i] < 0 || octets[i] > 255) {
                    return false;
                }
            } catch (NumberFormatException ex) {
                return false;
            }
        }
        return octets[0] == 10
                || octets[0] == 127
                || octets[0] == 0
                || (octets[0] == 169 && octets[1] == 254)
                || (octets[0] == 172 && octets[1] >= 16 && octets[1] <= 31)
                || (octets[0] == 192 && octets[1] == 168);
    }

    private record OriginAndContext(String origin, String host, String contextPath) {
    }
}
