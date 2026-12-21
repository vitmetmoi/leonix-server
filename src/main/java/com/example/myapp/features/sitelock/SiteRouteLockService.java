package com.example.myapp.features.sitelock;

import com.example.myapp.features.sitelock.SiteRouteLockDtos.Response;
import com.example.myapp.features.sitelock.SiteRouteLockDtos.UpdateRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class SiteRouteLockService {
    private static final Set<String> SUPPORTED_ROUTES = Set.of(
            "/studio/video", "/studio/image", "/studio/script", "/studio/sales", "/studio/banner",
            "/studio/thread", "/studio/faceless", "/studio/phongcach", "/studio/voice", "/studio/dialogue",
            "/studio/dub", "/studio/dub/batch", "/studio/ai-editor", "/studio/workflow", "/studio/flow",
            "/studio/batch", "/studio/motion", "/studio/metadata", "/studio/logo", "/studio/enhance",
            "/studio/social", "/studio/stitch", "/studio/tools", "/studio/library", "/studio/projects",
            "/studio/pricing", "/studio/wallet", "/studio/transactions", "/studio/profile");
    private static final Set<String> REASONS = Set.of("MAINTENANCE", "UPDATING", "COMING_SOON", "DISABLED");
    private final SiteRouteLockRepository repository;

    @Transactional(readOnly = true)
    public List<Response> list() {
        return SUPPORTED_ROUTES.stream().sorted().map(this::get).toList();
    }

    @Transactional(readOnly = true)
    public Response get(String routeKey) {
        String route = normalizeRoute(routeKey);
        if (!SUPPORTED_ROUTES.contains(route)) throw new IllegalArgumentException("Unsupported site route");
        return repository.findByRouteKey(route).map(this::map).orElseGet(() -> Response.builder()
                .routeKey(route).locked(false).reasonCode("MAINTENANCE").build());
    }

    @Transactional
    public Response update(String routeKey, UpdateRequest request) {
        String route = normalizeRoute(routeKey);
        if (!SUPPORTED_ROUTES.contains(route)) throw new IllegalArgumentException("Unsupported site route");
        String reason = request != null && request.getReasonCode() != null
                ? request.getReasonCode().trim().toUpperCase(Locale.ROOT) : "MAINTENANCE";
        if (!REASONS.contains(reason)) throw new IllegalArgumentException("Unsupported lock reason");
        SiteRouteLock lock = repository.findByRouteKey(route)
                .orElseGet(() -> SiteRouteLock.builder().routeKey(route).build());
        lock.setLocked(request != null && Boolean.TRUE.equals(request.getLocked()));
        lock.setReasonCode(reason);
        return map(repository.save(lock));
    }

    private Response map(SiteRouteLock lock) {
        return Response.builder().routeKey(lock.getRouteKey()).locked(Boolean.TRUE.equals(lock.getLocked()))
                .reasonCode(lock.getReasonCode()).updatedAt(lock.getUpdatedAt()).build();
    }

    private String normalizeRoute(String route) {
        return route == null ? "" : route.trim().replaceAll("/+$", "");
    }
}
