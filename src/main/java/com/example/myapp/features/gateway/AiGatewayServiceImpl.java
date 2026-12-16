package com.example.myapp.features.gateway;

import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.gateway.dto.*;
import com.example.myapp.features.requestaudit.RequestAuditService;
import com.example.myapp.features.upload.PublicMediaUrlResolver;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientResponseException;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiGatewayServiceImpl implements AiGatewayService {

    private final AiModelRepository aiModelRepository;
    private final AiCapabilityRepository aiCapabilityRepository;
    private final AiUpstreamEndpointRepository aiUpstreamEndpointRepository;
    private final AiModelPricingRepository aiModelPricingRepository;
    private final UpstreamHttpUtil upstreamHttpUtil;

    @Autowired(required = false)
    private PublicMediaUrlResolver publicMediaUrlResolver;

    void setPublicMediaUrlResolver(PublicMediaUrlResolver publicMediaUrlResolver) {
        this.publicMediaUrlResolver = publicMediaUrlResolver;
    }

    private final Map<String, String> stagedUpstreamMediaCache = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > 256;
                }
            }
    );

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    @Transactional(readOnly = true)
    public List<AiModelDto> getCatalog(String serviceType) {
        List<AiModel> models = (serviceType != null && !serviceType.isBlank())
                ? aiModelRepository.findByServiceTypeAndIsActiveTrueOrderByDisplayOrderAsc(serviceType.toUpperCase())
                : aiModelRepository.findByIsActiveTrueOrderByDisplayOrderAsc();

        return models.stream().map(this::mapToModelDto).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public AiModelDto getModel(String modelId) {
        AiModel model = aiModelRepository.findById(modelId)
                .orElseThrow(() -> new ResourceNotFoundException("AiModel", "id", modelId));
        return mapToModelDto(model);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AiModelPricingDto> getPricing(String modelId) {
        List<AiModelPricing> pricingList = (modelId != null && !modelId.isBlank())
                ? aiModelPricingRepository.findByModelId(modelId)
                : aiModelPricingRepository.findAll();

        return pricingList.stream().map(p -> AiModelPricingDto.builder()
                .id(p.getId())
                .modelId(p.getModel().getId())
                .capabilityCode(p.getCapabilityCode())
                .resolution(p.getResolution())
                .duration(p.getDuration())
                .priceUnit(p.getPriceUnit())
                .sellPrice(p.getSellPrice())
                .build()).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal calculatePrice(String modelId, String capabilityCode, String resolution, String duration, Integer charCount) {
        List<AiModelPricing> tiers = modelId != null ? aiModelPricingRepository.findByModelId(modelId) : Collections.emptyList();
        String targetCap = normToken(capabilityCode);
        String targetRes = normToken(resolution);
        String targetDur = normToken(duration);

        AiModelPricing matched = findBestPricingMatch(tiers, targetCap, targetRes, targetDur);
        if (matched != null) {
            if ("PER_1K_CHARS".equalsIgnoreCase(matched.getPriceUnit()) && charCount != null) {
                double blocks = Math.ceil((double) Math.max(1, charCount) / 1000.0);
                return matched.getSellPrice().multiply(BigDecimal.valueOf(blocks));
            }
            return matched.getSellPrice();
        }

        // Default baseline pricing if not seeded yet
        if ("tts".equalsIgnoreCase(capabilityCode)) {
            return BigDecimal.valueOf(364);
        } else if ("t2i".equalsIgnoreCase(capabilityCode) || "i2i".equalsIgnoreCase(capabilityCode)) {
            return BigDecimal.valueOf(100);
        }
        return BigDecimal.valueOf(504); // Default 8s 720p Grok video
    }

    private AiModelPricing findBestPricingMatch(List<AiModelPricing> tiers, String targetCap, String targetRes, String targetDur) {
        if (tiers == null || tiers.isEmpty()) return null;

        // 1. Exact capability + resolution + duration (treating null and blank equivalently)
        for (AiModelPricing p : tiers) {
            if ((targetCap.isEmpty() || normToken(p.getCapabilityCode()).equals(targetCap))
                    && normToken(p.getResolution()).equals(targetRes)
                    && normToken(p.getDuration()).equals(targetDur)) {
                return p;
            }
        }
        // 2. Capability + resolution (no duration dimension on tier)
        if (!targetRes.isEmpty()) {
            for (AiModelPricing p : tiers) {
                if ((targetCap.isEmpty() || normToken(p.getCapabilityCode()).equals(targetCap))
                        && normToken(p.getResolution()).equals(targetRes)
                        && normToken(p.getDuration()).isEmpty()) {
                    return p;
                }
            }
        }
        // 3. Capability + duration (no resolution dimension on tier)
        if (!targetDur.isEmpty()) {
            for (AiModelPricing p : tiers) {
                if ((targetCap.isEmpty() || normToken(p.getCapabilityCode()).equals(targetCap))
                        && normToken(p.getResolution()).isEmpty()
                        && normToken(p.getDuration()).equals(targetDur)) {
                    return p;
                }
            }
        }
        // 4. Flat rate tier for capability (both resolution and duration blank)
        if (!targetCap.isEmpty()) {
            for (AiModelPricing p : tiers) {
                if (normToken(p.getCapabilityCode()).equals(targetCap)
                        && normToken(p.getResolution()).isEmpty()
                        && normToken(p.getDuration()).isEmpty()) {
                    return p;
                }
            }
            // 5. Any tier for capability
            for (AiModelPricing p : tiers) {
                if (normToken(p.getCapabilityCode()).equals(targetCap)) {
                    return p;
                }
            }
        }
        return null;
    }

    private static String normToken(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    @Override
    @Transactional
    public UpstreamExecutionResult dispatchWithFallback(String modelId, String capabilityCode, Map<String, Object> params) {
        log.info("Dispatching task for model '{}' with capability '{}'", modelId, capabilityCode);

        AiCapability capability = resolveActiveCapability(modelId, capabilityCode);

        if (capability == null || capability.getDispatchGroup() == null) {
            log.warn("No dispatch group mapped for model '{}' & capability '{}', using mock fallback worker", modelId, capabilityCode);
            return UpstreamExecutionResult.builder()
                    .success(true)
                    .upstreamName("Default Internal Worker")
                    .endpointUrl("local://internal-worker")
                    .httpMethod("LOCAL")
                    .priorityUsed(1)
                    .workerTaskId("task_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12))
                    .attemptsCount(1)
                    .build();
        }

        AiDispatchGroup dispatchGroup = capability.getDispatchGroup();
        List<AiUpstreamEndpoint> upstreams = aiUpstreamEndpointRepository
                .findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(dispatchGroup.getId());

        if (upstreams.isEmpty()) {
            log.warn("Dispatch group '{}' has no active upstreams, fallback to internal engine", dispatchGroup.getGroupCode());
            return UpstreamExecutionResult.builder()
                    .success(true)
                    .upstreamName("Default Dispatch Worker")
                    .endpointUrl("local://gateway")
                    .httpMethod("LOCAL")
                    .priorityUsed(1)
                    .workerTaskId("task_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12))
                    .attemptsCount(1)
                    .build();
        }

        int attempts = 0;
        List<String> errors = new ArrayList<>();
        AiUpstreamEndpoint lastAttempted = null;
        String lastEndpointUrl = null;
        String lastRenderedBody = null;
        String lastRawResponse = null;

        for (AiUpstreamEndpoint upstream : upstreams) {
            attempts++;
            log.info("Attempting upstream #{} [Priority {}]: {}", attempts, upstream.getPriority(), upstream.getName());

            try {
                // Check circuit breaker before resolving/staging media assets
                if ("SUSPENDED".equalsIgnoreCase(upstream.getHealthStatus()) && upstream.getConsecutiveFailures() > 5) {
                    log.warn("Upstream '{}' is SUSPENDED by Circuit Breaker. Skipping to next priority.", upstream.getName());
                    continue;
                }

                // Resolve the final dispatch URL and stage non-public local reference images if needed
                String interpolatedUrl = interpolate(upstream.getEndpointUrl(), params);
                Map<String, Object> effectiveParams = resolveUpstreamMediaParams(upstream, interpolatedUrl, params);
                lastAttempted = upstream;
                lastEndpointUrl = interpolatedUrl;
                lastRenderedBody = injectMediaFieldsIfMissing(
                        upstream,
                        upstreamHttpUtil.renderRequestBody(upstream, effectiveParams),
                        effectiveParams
                );
                lastRawResponse = null;

                // Execute the real upstream call and interpret its response
                JsonNode respRoot = upstreamHttpUtil.executeCallWithRenderedBody(upstream, effectiveParams, lastRenderedBody);
                String dispatchRawResponse = (respRoot != null && !respRoot.isNull()) ? respRoot.toString() : null;
                String workerTaskId = upstreamHttpUtil.resolveMapping(upstream, respRoot, "job_id");
                String status = upstreamHttpUtil.resolveMapping(upstream, respRoot, "status");
                String upstreamError = upstreamHttpUtil.resolveMapping(upstream, respRoot, "error");
                String transcriptSrt = upstreamHttpUtil.resolveMapping(upstream, respRoot, "transcript_srt");
                String progressRaw = upstreamHttpUtil.resolveMapping(upstream, respRoot, "progress");
                Integer initialProgress = parseNullableInt(progressRaw);
                String outputUrl = normalizeOutputUrl(
                        upstreamHttpUtil.resolveMapping(upstream, respRoot, "output_url"),
                        interpolatedUrl
                );

                boolean isFailed = status != null
                        && (status.equalsIgnoreCase("FAILED") || status.equalsIgnoreCase("FAILURE")
                            || status.equalsIgnoreCase("ERROR") || status.equalsIgnoreCase("CANCELLED")
                            || status.equalsIgnoreCase("CANCELED"));
                if (isFailed) {
                    throw new IllegalStateException(
                            upstreamError != null && !upstreamError.isBlank()
                                    ? upstreamError
                                    : "Upstream returned failure status: " + status
                    );
                }

                boolean hasOutput = outputUrl != null && !outputUrl.isBlank();
                boolean explicitCompleted = status != null
                        && (status.equalsIgnoreCase("COMPLETED") || status.equalsIgnoreCase("SUCCEEDED")
                            || status.equalsIgnoreCase("SUCCESS") || status.equalsIgnoreCase("DONE"));
                boolean hasPollingUrl = upstream.getPollingUrlTemplate() != null && !upstream.getPollingUrlTemplate().isBlank();
                boolean synchronousDirectOutput = hasOutput
                        && (!hasPollingUrl || workerTaskId == null || workerTaskId.isBlank());
                boolean completedNow = explicitCompleted || synchronousDirectOutput;

                // Upstream execution success
                upstream.setConsecutiveFailures(0);
                upstream.setHealthStatus("HEALTHY");
                aiUpstreamEndpointRepository.save(upstream);

                String rawApiKey = upstream.getApiKeyEncrypted();
                String normalizedMethod = upstream.getHttpMethod() != null ? upstream.getHttpMethod().toUpperCase() : "POST";
                UpstreamExecutionResult.UpstreamExecutionResultBuilder b = UpstreamExecutionResult.builder()
                        .success(true)
                        .upstreamName(upstream.getName())
                        .endpointUrl(RequestAuditService.sanitizeWithApiKey(interpolatedUrl, rawApiKey))
                        .httpMethod(normalizedMethod)
                        .apiKeyMasked(RequestAuditService.maskApiKey(rawApiKey))
                        .renderedRequestBody(RequestAuditService.sanitizeWithApiKey(lastRenderedBody, rawApiKey))
                        .rawResponse(dispatchRawResponse)
                        .priorityUsed(upstream.getPriority())
                        .workerTaskId(workerTaskId != null ? workerTaskId : "task_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12))
                        .attemptsCount(attempts)
                        .upstreamEndpointId(upstream.getId())
                        .pollingUrlTemplate(upstream.getPollingUrlTemplate())
                        .responseMapping(upstream.getResponseMapping())
                        .status(completedNow && status == null ? "COMPLETED" : status)
                        .progress(completedNow && hasOutput ? Integer.valueOf(100) : initialProgress)
                        .transcriptSrt(transcriptSrt)
                        .asynchronous(!completedNow);

                if (completedNow && hasOutput) {
                    b.outputUrl(outputUrl).progress(100);
                }
                return b.build();

            } catch (Exception e) {
                log.error("Failed calling upstream '{}': {}. Falling back to next upstream...", upstream.getName(), e.getMessage());
                if (e instanceof RestClientResponseException rce) {
                    lastRawResponse = rce.getResponseBodyAsString();
                }
                errors.add(upstream.getName() + " -> " + e.getMessage());

                upstream.setConsecutiveFailures(upstream.getConsecutiveFailures() + 1);
                upstream.setLastFailedAt(LocalDateTime.now());
                upstream.setLastErrorMessage(e.getMessage());
                if (upstream.getConsecutiveFailures() >= 3) {
                    upstream.setHealthStatus("DEGRADED");
                }
                aiUpstreamEndpointRepository.save(upstream);
            }
        }

        String lastRawApiKey = lastAttempted != null ? lastAttempted.getApiKeyEncrypted() : null;
        return UpstreamExecutionResult.builder()
                .success(false)
                .upstreamName(lastAttempted != null ? lastAttempted.getName() : null)
                .upstreamEndpointId(lastAttempted != null ? lastAttempted.getId() : null)
                .endpointUrl(RequestAuditService.sanitizeWithApiKey(lastEndpointUrl, lastRawApiKey))
                .httpMethod(lastAttempted != null && lastAttempted.getHttpMethod() != null ? lastAttempted.getHttpMethod().toUpperCase() : null)
                .apiKeyMasked(RequestAuditService.maskApiKey(lastRawApiKey))
                .renderedRequestBody(RequestAuditService.sanitizeWithApiKey(lastRenderedBody, lastRawApiKey))
                .rawResponse(lastRawResponse)
                .errorMessage("All " + attempts + " upstreams in fallback chain failed: " + String.join("; ", errors))
                .attemptsCount(attempts)
                .build();
    }

    private AiCapability resolveActiveCapability(String modelId, String capabilityCode) {
        if (capabilityCode != null && !capabilityCode.isBlank()) {
            Optional<AiCapability> exact = aiCapabilityRepository
                    .findByModelIdAndCapabilityCodeAndIsActiveTrue(modelId, capabilityCode.trim());
            if (exact.isPresent()) {
                return exact.get();
            }
            Optional<AiCapability> lower = aiCapabilityRepository
                    .findByModelIdAndCapabilityCodeAndIsActiveTrue(modelId, capabilityCode.trim().toLowerCase(Locale.ROOT));
            if (lower.isPresent()) {
                return lower.get();
            }
        }
        return aiCapabilityRepository.findByModelIdAndIsActiveTrue(modelId).stream()
                .filter(c -> c.getDispatchGroup() != null)
                .findFirst()
                .orElse(null);
    }

    private Map<String, Object> resolveUpstreamMediaParams(
            AiUpstreamEndpoint upstream,
            String interpolatedEndpointUrl,
            Map<String, Object> rawParams
    ) {
        if (rawParams == null || rawParams.isEmpty()) {
            return rawParams;
        }
        String configuredUploadUrl = (upstream.getMediaUploadUrl() != null && !upstream.getMediaUploadUrl().isBlank())
                ? interpolate(upstream.getMediaUploadUrl().trim(), rawParams)
                : null;
        if (publicMediaUrlResolver == null && configuredUploadUrl == null) {
            return rawParams;
        }

        List<String> rawRefs = extractStringListParam(rawParams, "referenceImages", "REFERENCE_IMAGES");
        String singleRef = extractFirstNonBlankParam(rawParams, "referenceImageUrl", "REFERENCE_IMAGE_URL");
        if (rawRefs.isEmpty() && singleRef != null) {
            rawRefs = List.of(singleRef);
        }
        String drivingVideo = extractFirstNonBlankParam(
                rawParams, "drivingVideoUrl", "DRIVING_VIDEO_URL", "videoUrl", "VIDEO_URL", "motionVideoUrl", "MOTION_VIDEO_URL");
        if (drivingVideo == null) {
            List<String> rawVideos = extractStringListParam(rawParams, "referenceVideos", "REFERENCE_VIDEOS");
            if (!rawVideos.isEmpty()) {
                drivingVideo = rawVideos.get(0);
            }
        }
        if (rawRefs.isEmpty() && drivingVideo == null) {
            return rawParams;
        }

        boolean upstreamIsPublic = publicMediaUrlResolver != null
                ? publicMediaUrlResolver.isPublicHttpUrl(interpolatedEndpointUrl)
                : PublicMediaUrlResolver.isProbablyPublicHost(safeHost(interpolatedEndpointUrl));
        Map<String, Object> effective = new HashMap<>(rawParams);

        if (!rawRefs.isEmpty()) {
            List<String> resolvedRefs = new ArrayList<>(rawRefs.size());
            boolean changed = false;
            for (String ref : rawRefs) {
                String resolved = resolveOrStageSingleMedia(
                        upstream, interpolatedEndpointUrl, configuredUploadUrl, effective, ref, upstreamIsPublic, false);
                if (resolved != null && !resolved.isBlank()) {
                    resolvedRefs.add(resolved);
                    if (!resolved.equals(ref)) {
                        changed = true;
                    }
                }
            }
            if (changed || !resolvedRefs.equals(rawRefs)) {
                effective.put("referenceImages", resolvedRefs);
                effective.put("REFERENCE_IMAGES", resolvedRefs);
                String first = resolvedRefs.isEmpty() ? "" : resolvedRefs.get(0);
                effective.put("referenceImageUrl", first);
                effective.put("REFERENCE_IMAGE_URL", first);
            }
        }

        if (drivingVideo != null) {
            String resolvedVideo = resolveOrStageSingleMedia(
                    upstream, interpolatedEndpointUrl, configuredUploadUrl, effective, drivingVideo, upstreamIsPublic, true);
            if (resolvedVideo != null && !resolvedVideo.equals(drivingVideo)) {
                effective.put("drivingVideoUrl", resolvedVideo);
                effective.put("DRIVING_VIDEO_URL", resolvedVideo);
                effective.put("referenceVideos", resolvedVideo.isBlank() ? Collections.emptyList() : List.of(resolvedVideo));
                effective.put("REFERENCE_VIDEOS", resolvedVideo.isBlank() ? Collections.emptyList() : List.of(resolvedVideo));
                effective.put("videoUrl", resolvedVideo);
                effective.put("VIDEO_URL", resolvedVideo);
                effective.put("motionVideoUrl", resolvedVideo);
                effective.put("MOTION_VIDEO_URL", resolvedVideo);
            }
        }
        return effective;
    }

    private String resolveOrStageSingleMedia(
            AiUpstreamEndpoint upstream,
            String interpolatedEndpointUrl,
            String configuredUploadUrl,
            Map<String, Object> params,
            String rawUrl,
            boolean upstreamIsPublic,
            boolean isVideoField
    ) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return rawUrl;
        }
        String candidate = publicMediaUrlResolver != null
                ? publicMediaUrlResolver.toPublicUrl(rawUrl.trim())
                : rawUrl.trim();
        String lower = candidate.toLowerCase(Locale.ROOT);

        // When node has explicit mediaUploadUrl (separate upload method required by upstream):
        // always upload images via that endpoint unless candidate is already hosted on that upstream host.
        if (configuredUploadUrl != null) {
            if (isVideoField) {
                return candidate;
            }
            if (isSameHost(candidate, configuredUploadUrl)) {
                return candidate;
            }
            Path localFile = publicMediaUrlResolver != null ? publicMediaUrlResolver.resolveLocalUploadPath(candidate) : null;
            if (localFile != null && Files.isRegularFile(localFile)
                    && (publicMediaUrlResolver == null || publicMediaUrlResolver.isStageableImageFile(localFile))) {
                String staged = stageLocalImageToUpstream(upstream, configuredUploadUrl, params, localFile);
                if (staged != null && !staged.isBlank()) {
                    return staged;
                }
            }
            if (lower.startsWith("data:image/")) {
                String staged = stageDataUriToUpstream(upstream, configuredUploadUrl, params, candidate);
                if (staged != null && !staged.isBlank()) {
                    return staged;
                }
            } else if ((lower.startsWith("http://") || lower.startsWith("https://"))
                    && PublicMediaUrlResolver.isProbablyPublicHost(safeHost(candidate))) {
                String staged = stageRemoteImageUrlToUpstream(upstream, configuredUploadUrl, params, candidate);
                if (staged != null && !staged.isBlank()) {
                    return staged;
                }
            }
            return candidate;
        }

        // Standard direct-URL path when upstream does NOT require a separate media upload URL:
        if (lower.startsWith("data:") || (publicMediaUrlResolver != null && publicMediaUrlResolver.isPublicHttpUrl(candidate))) {
            return candidate;
        }
        if (!upstreamIsPublic || publicMediaUrlResolver == null) {
            return candidate;
        }

        Path localFile = publicMediaUrlResolver.resolveLocalUploadPath(candidate);
        if (localFile == null || !Files.isRegularFile(localFile)) {
            return candidate;
        }
        if (isVideoField) {
            log.warn("Reference video URL '{}' is non-public when calling '{}'; set APP_PUBLIC_BASE_URL to a public HTTPS domain so external upstreams can download videos.",
                    candidate, upstream.getName());
            return candidate;
        }
        if (!publicMediaUrlResolver.isStageableImageFile(localFile)) {
            return candidate;
        }

        String uploadUrl = deriveMediaUploadUrl(interpolatedEndpointUrl);
        if (uploadUrl == null) {
            return candidate;
        }
        String staged = stageLocalImageToUpstream(upstream, uploadUrl, params, localFile);
        return (staged != null && !staged.isBlank()) ? staged : candidate;
    }

    private String stageLocalImageToUpstream(
            AiUpstreamEndpoint upstream,
            String uploadUrl,
            Map<String, Object> params,
            Path localFile
    ) {
        try {
            long mtime = Files.getLastModifiedTime(localFile).toMillis();
            long size = Files.size(localFile);
            String cacheKey = uploadUrl + "|" + localFile.toAbsolutePath().normalize() + "|" + mtime + "|" + size;
            String cached = stagedUpstreamMediaCache.get(cacheKey);
            if (cached != null && !cached.isBlank()) {
                return cached;
            }

            JsonNode resp = upstreamHttpUtil.executeMultipartUpload(upstream, uploadUrl, params, localFile);
            String uploadedUrl = extractUploadedMediaUrl(resp, uploadUrl);
            if (uploadedUrl != null && !uploadedUrl.isBlank()) {
                stagedUpstreamMediaCache.put(cacheKey, uploadedUrl);
                log.info("Staged local reference image '{}' to upstream '{}' -> {}",
                        localFile.getFileName(), upstream.getName(), uploadedUrl);
                return uploadedUrl;
            }
            log.warn("Upstream '{}' media upload returned no usable URL for '{}': {}",
                    upstream.getName(), localFile.getFileName(), resp);
        } catch (Exception ex) {
            log.warn("Failed to stage local reference image '{}' to '{}': {}",
                    localFile.getFileName(), uploadUrl, ex.getMessage());
        }
        return null;
    }

    private String stageRemoteImageUrlToUpstream(
            AiUpstreamEndpoint upstream,
            String uploadUrl,
            Map<String, Object> params,
            String remoteImageUrl
    ) {
        try {
            String cacheKey = uploadUrl + "|url|" + remoteImageUrl;
            String cached = stagedUpstreamMediaCache.get(cacheKey);
            if (cached != null && !cached.isBlank()) {
                return cached;
            }

            byte[] bytes = upstreamHttpUtil.downloadRemoteBytes(remoteImageUrl);
            if (bytes == null || bytes.length == 0 || bytes.length > 8L * 1024L * 1024L) {
                log.warn("Skipped remote reference re-upload for '{}' (size invalid: {})",
                        remoteImageUrl, bytes != null ? bytes.length : 0);
                return null;
            }
            String filename = inferImageFilename(remoteImageUrl);
            JsonNode resp = upstreamHttpUtil.executeMultipartBytesUpload(upstream, uploadUrl, params, bytes, filename);
            String uploadedUrl = extractUploadedMediaUrl(resp, uploadUrl);
            if (uploadedUrl != null && !uploadedUrl.isBlank()) {
                stagedUpstreamMediaCache.put(cacheKey, uploadedUrl);
                log.info("Staged external reference URL '{}' to upstream '{}' -> {}",
                        remoteImageUrl, upstream.getName(), uploadedUrl);
                return uploadedUrl;
            }
        } catch (Exception ex) {
            log.warn("Failed to re-upload external reference URL '{}' to '{}': {}",
                    remoteImageUrl, uploadUrl, ex.getMessage());
        }
        return null;
    }

    private String stageDataUriToUpstream(
            AiUpstreamEndpoint upstream,
            String uploadUrl,
            Map<String, Object> params,
            String dataUri
    ) {
        try {
            int commaIdx = dataUri.indexOf(',');
            if (commaIdx < 0) return null;
            String meta = dataUri.substring(0, commaIdx).toLowerCase(Locale.ROOT);
            if (!meta.contains(";base64")) return null;
            byte[] bytes = Base64.getDecoder().decode(dataUri.substring(commaIdx + 1).trim());
            if (bytes.length == 0 || bytes.length > 8L * 1024L * 1024L) {
                return null;
            }
            String ext = meta.contains("jpeg") || meta.contains("jpg") ? "jpg"
                    : meta.contains("webp") ? "webp"
                    : meta.contains("gif") ? "gif" : "png";
            JsonNode resp = upstreamHttpUtil.executeMultipartBytesUpload(upstream, uploadUrl, params, bytes, "reference." + ext);
            return extractUploadedMediaUrl(resp, uploadUrl);
        } catch (Exception ex) {
            log.warn("Failed to upload base64 reference image to '{}': {}", uploadUrl, ex.getMessage());
            return null;
        }
    }

    private boolean isSameHost(String urlA, String urlB) {
        String hostA = safeHost(urlA);
        String hostB = safeHost(urlB);
        return hostA != null && hostB != null && hostA.equalsIgnoreCase(hostB);
    }

    private String safeHost(String url) {
        if (url == null || url.isBlank()) return null;
        try {
            return URI.create(url.trim()).getHost();
        } catch (Exception ex) {
            return null;
        }
    }

    private String inferImageFilename(String imageUrl) {
        try {
            String path = URI.create(imageUrl).getPath();
            if (path != null) {
                int slash = path.lastIndexOf('/');
                String last = slash >= 0 ? path.substring(slash + 1) : path;
                String lower = last.toLowerCase(Locale.ROOT);
                if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                        || lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".gif")) {
                    return last;
                }
            }
        } catch (Exception ignored) {
        }
        return "reference.png";
    }

    /**
     * When a node explicitly configures {@code mediaUploadUrl} (separate reference upload)
     * and the node's JSON request body template forgot {@code referenceImages}/{@code mode},
     * inject the uploaded URLs and effective mode so upstream providers do not silently drop refs.
     */
    private String injectMediaFieldsIfMissing(
            AiUpstreamEndpoint upstream,
            String renderedBody,
            Map<String, Object> params
    ) {
        if (upstream.getMediaUploadUrl() == null || upstream.getMediaUploadUrl().isBlank()
                || renderedBody == null || renderedBody.isBlank() || params == null) {
            return renderedBody;
        }
        String trimmed = renderedBody.trim();
        if (!trimmed.startsWith("{")) {
            return renderedBody;
        }
        List<String> refs = extractStringListParam(params, "referenceImages", "REFERENCE_IMAGES");
        List<String> videos = extractStringListParam(params, "referenceVideos", "REFERENCE_VIDEOS");
        if (refs.isEmpty() && videos.isEmpty()) {
            return renderedBody;
        }
        try {
            JsonNode parsed = MAPPER.readTree(trimmed);
            if (!(parsed instanceof com.fasterxml.jackson.databind.node.ObjectNode obj)) {
                return renderedBody;
            }
            boolean modified = false;
            boolean addedRefsOrVideos = false;
            if (!refs.isEmpty() && !obj.has("referenceImages") && !obj.has("reference_images")) {
                var arr = obj.putArray("referenceImages");
                for (String ref : refs) {
                    arr.add(ref);
                }
                modified = true;
                addedRefsOrVideos = true;
            }
            if (!videos.isEmpty() && !obj.has("referenceVideos") && !obj.has("reference_videos")) {
                var arr = obj.putArray("referenceVideos");
                for (String v : videos) {
                    arr.add(v);
                }
                modified = true;
                addedRefsOrVideos = true;
            }
            if (addedRefsOrVideos && !obj.has("mode")) {
                String modeVal = extractFirstNonBlankParam(params, "mode", "MODE");
                String effectiveMode;
                if (!videos.isEmpty() && !refs.isEmpty()) {
                    effectiveMode = "motion";
                } else if (refs.size() >= 2 && ("i2v".equalsIgnoreCase(modeVal) || modeVal == null)) {
                    effectiveMode = "r2v";
                } else {
                    effectiveMode = (modeVal != null && !modeVal.isBlank()) ? modeVal : "i2v";
                }
                obj.put("mode", effectiveMode);
                modified = true;
            }
            return modified ? MAPPER.writeValueAsString(obj) : renderedBody;
        } catch (Exception ex) {
            return renderedBody;
        }
    }

    private String deriveMediaUploadUrl(String endpointUrl) {
        if (endpointUrl == null || endpointUrl.isBlank()) {
            return null;
        }
        try {
            URI uri = URI.create(endpointUrl.trim());
            if (uri.getScheme() == null || uri.getAuthority() == null) {
                return null;
            }
            String path = uri.getRawPath();
            String uploadPath = "/v1/media/upload";
            if (path != null) {
                int v1Idx = path.indexOf("/v1/");
                if (v1Idx >= 0) {
                    uploadPath = path.substring(0, v1Idx) + "/v1/media/upload";
                }
            }
            return new URI(uri.getScheme(), uri.getAuthority(), uploadPath, null, null).toString();
        } catch (Exception ex) {
            return null;
        }
    }

    private String extractUploadedMediaUrl(JsonNode root, String uploadUrl) {
        if (root == null || root.isNull()) {
            return null;
        }
        String[] candidates = {
                textAt(root, "url"),
                textAt(root, "fileUrl"),
                textAt(root, "file_url"),
                textAt(root, "imageUrl"),
                textAt(root, "image_url"),
                textAt(root.get("data"), "url"),
                textAt(root.get("data"), "fileUrl"),
                textAt(root.get("data"), "file_url"),
                textAt(root.get("data"), "imageUrl"),
                textAt(root.get("data"), "image_url")
        };
        for (String cand : candidates) {
            if (cand != null && !cand.isBlank()) {
                return normalizeOutputUrl(cand.trim(), uploadUrl);
            }
        }
        return null;
    }

    private String textAt(JsonNode node, String field) {
        if (node == null || node.isNull() || !node.has(field)) {
            return null;
        }
        JsonNode val = node.get(field);
        return (val != null && val.isTextual()) ? val.asText() : null;
    }

    private List<String> extractStringListParam(Map<String, Object> params, String... keys) {
        for (String key : keys) {
            Object val = params.get(key);
            if (val instanceof Collection<?> col && !col.isEmpty()) {
                List<String> out = new ArrayList<>();
                for (Object item : col) {
                    if (item != null && !item.toString().isBlank()) {
                        out.add(item.toString().trim());
                    }
                }
                if (!out.isEmpty()) {
                    return out;
                }
            }
        }
        return Collections.emptyList();
    }

    private String extractFirstNonBlankParam(Map<String, Object> params, String... keys) {
        for (String key : keys) {
            Object val = params.get(key);
            if (val != null && !val.toString().isBlank()) {
                return val.toString().trim();
            }
        }
        return null;
    }

    private String normalizeOutputUrl(String outputUrl, String endpointUrl) {
        if (outputUrl == null || outputUrl.isBlank()
                || outputUrl.startsWith("http://") || outputUrl.startsWith("https://")) {
            return outputUrl;
        }
        try {
            URI base = URI.create(endpointUrl);
            String path = outputUrl.startsWith("/") ? outputUrl : "/" + outputUrl;
            return new URI(base.getScheme(), base.getAuthority(), path, null, null).toString();
        } catch (Exception ex) {
            return outputUrl;
        }
    }

    private Integer parseNullableInt(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return (int) Double.parseDouble(value.replace("%", "").trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String interpolate(String template, Map<String, Object> params) {
        if (template == null || params == null) return template;
        String result = template;
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            String placeholder = "{{" + entry.getKey() + "}}";
            String val = entry.getValue() != null ? entry.getValue().toString() : "";
            result = result.replace(placeholder, val);
        }
        return result;
    }

    private AiModelDto mapToModelDto(AiModel model) {
        List<AiCapabilityDto> capDtos = (model.getCapabilitiesList() != null)
                ? model.getCapabilitiesList().stream().map(c -> AiCapabilityDto.builder()
                        .id(c.getId())
                        .capabilityCode(c.getCapabilityCode())
                        .name(c.getName())
                        .supportedResolutions(c.getSupportedResolutions())
                        .supportedDurations(c.getSupportedDurations())
                        .supportedAspectRatios(c.getSupportedAspectRatios())
                        .dispatchGroupId(c.getDispatchGroup() != null ? c.getDispatchGroup().getId() : null)
                        .build()).collect(Collectors.toList())
                : Collections.emptyList();

        return AiModelDto.builder()
                .id(model.getId())
                .name(model.getName())
                .provider(model.getProvider())
                .providerName(model.getProviderName())
                .providerAvatarUrl(model.getAiProvider() != null ? model.getAiProvider().getEffectiveAvatarUrl() : null)
                .serviceType(model.getServiceType())
                .capabilities(model.getCapabilities())
                .avatarUrl(model.getAvatarUrl())
                .isMaintenance(model.getIsMaintenance())
                .capabilitiesList(capDtos)
                .build();
    }
}
