package com.example.myapp.features.requestaudit;

import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.gateway.AiUpstreamEndpoint;
import com.example.myapp.features.gateway.AiUpstreamEndpointRepository;
import com.example.myapp.features.generator.AiJob;
import com.example.myapp.features.generator.AiJobRepository;
import com.example.myapp.features.requestaudit.dto.RequestHistoryResponse;
import com.example.myapp.features.script.ScriptHistory;
import com.example.myapp.features.script.ScriptHistoryRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RequestAuditQueryService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final AiRequestHistoryRepository historyRepository;
    private final AiRequestErrorRepository errorRepository;
    private final AiJobRepository aiJobRepository;
    private final ScriptHistoryRepository scriptHistoryRepository;
    private final AiUpstreamEndpointRepository upstreamEndpointRepository;

    public Page<RequestHistoryResponse> searchHistory(
            String query,
            String serviceType,
            String modelId,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = (size > 0 && size <= 100) ? size : 50;
        Page<AiRequestHistory> pageResult = historyRepository.searchHistory(
                normalizeFilter(query),
                normalizeFilter(serviceType),
                normalizeFilter(modelId),
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "completedAt"))
        );
        List<RequestHistoryResponse> enriched = enrichHistoryList(pageResult.getContent());
        return new PageImpl<>(enriched, pageResult.getPageable(), pageResult.getTotalElements());
    }

    public RequestHistoryResponse getHistoryDetail(Long id) {
        AiRequestHistory row = historyRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("AiRequestHistory", "id", id));
        return enrichHistoryList(List.of(row)).get(0);
    }

    public Page<AiRequestError> searchErrors(
            String query,
            String serviceType,
            String stage,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = (size > 0 && size <= 100) ? size : 50;
        return errorRepository.searchErrors(
                normalizeFilter(query),
                normalizeFilter(serviceType),
                normalizeFilter(stage),
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "failedAt"))
        );
    }

    public AiRequestError getErrorDetail(Long id) {
        return errorRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("AiRequestError", "id", id));
    }

    private List<RequestHistoryResponse> enrichHistoryList(List<AiRequestHistory> rows) {
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }

        Set<String> lookupUuids = new LinkedHashSet<>();
        Set<Long> lookupEndpointIds = new LinkedHashSet<>();

        for (AiRequestHistory h : rows) {
            if (needsEnrichment(h) && hasText(h.getJobUuid())) {
                lookupUuids.add(h.getJobUuid());
            }
            if (h.getUpstreamEndpointId() != null && needsEndpointEnrichment(h)) {
                lookupEndpointIds.add(h.getUpstreamEndpointId());
            }
        }

        Map<String, AiJob> jobsByUuid = lookupUuids.isEmpty()
                ? Collections.emptyMap()
                : aiJobRepository.findByJobUuidIn(lookupUuids).stream()
                        .collect(Collectors.toMap(AiJob::getJobUuid, Function.identity(), (a, b) -> a));

        Map<String, ScriptHistory> scriptsByUuid = lookupUuids.isEmpty()
                ? Collections.emptyMap()
                : scriptHistoryRepository.findByRequestUuidIn(lookupUuids).stream()
                        .filter(s -> !jobsByUuid.containsKey(s.getRequestUuid()))
                        .collect(Collectors.toMap(ScriptHistory::getRequestUuid, Function.identity(), (a, b) -> a));

        for (AiJob job : jobsByUuid.values()) {
            if (job.getUpstreamEndpointId() != null) {
                lookupEndpointIds.add(job.getUpstreamEndpointId());
            }
        }

        Map<Long, AiUpstreamEndpoint> endpointsById = lookupEndpointIds.isEmpty()
                ? Collections.emptyMap()
                : upstreamEndpointRepository.findAllById(lookupEndpointIds).stream()
                        .collect(Collectors.toMap(AiUpstreamEndpoint::getId, Function.identity(), (a, b) -> a));

        List<RequestHistoryResponse> result = new ArrayList<>(rows.size());
        for (AiRequestHistory h : rows) {
            AiJob job = jobsByUuid.get(h.getJobUuid());
            ScriptHistory script = scriptsByUuid.get(h.getJobUuid());
            Long endpointId = h.getUpstreamEndpointId() != null
                    ? h.getUpstreamEndpointId()
                    : (job != null ? job.getUpstreamEndpointId() : null);
            AiUpstreamEndpoint endpoint = endpointId != null ? endpointsById.get(endpointId) : null;

            String inputMode = firstNonBlank(
                    h.getInputMode(),
                    job != null ? job.getInputMode() : null,
                    script != null ? script.getNarrationStyle() : null
            );
            String httpMethod = firstNonBlank(
                    h.getHttpMethod(),
                    job != null ? job.getHttpMethod() : null,
                    endpoint != null ? endpoint.getHttpMethod() : null
            );
            String requestEndpoint = firstNonBlank(
                    h.getRequestEndpoint(),
                    job != null ? job.getRequestEndpoint() : null
            );
            String upstreamName = firstNonBlank(
                    h.getUpstreamName(),
                    job != null ? job.getUpstreamName() : null,
                    endpoint != null ? endpoint.getName() : null,
                    script != null ? script.getProvider() : null
            );
            String rawEpUrl = endpoint != null
                    ? RequestAuditService.sanitizeWithApiKey(endpoint.getEndpointUrl(), endpoint.getApiKeyEncrypted())
                    : null;
            String upstreamEndpoint = firstNonBlank(
                    h.getUpstreamEndpoint(),
                    job != null ? job.getUpstreamEndpoint() : null,
                    rawEpUrl
            );
            String workerTaskId = firstNonBlank(
                    h.getWorkerTaskId(),
                    job != null ? job.getWorkerTaskId() : null
            );
            String requestParams = firstNonBlank(
                    h.getRequestParams(),
                    job != null ? job.getRequestParams() : null,
                    job != null ? buildFallbackJobParams(h, job) : null,
                    script != null ? buildFallbackScriptParams(script) : null
            );
            String requestBody = firstNonBlank(
                    h.getRequestBody(),
                    job != null ? job.getRequestBody() : null
            );
            String apiKeyMasked = firstNonBlank(
                    h.getApiKeyMasked(),
                    job != null ? job.getApiKeyMasked() : null,
                    endpoint != null ? RequestAuditService.maskApiKey(endpoint.getApiKeyEncrypted()) : null
            );
            String upstreamResponse = firstNonBlank(
                    h.getUpstreamResponse(),
                    job != null ? job.getUpstreamResponse() : null
            );

            result.add(RequestHistoryResponse.builder()
                    .id(h.getId())
                    .jobUuid(h.getJobUuid())
                    .userEmail(h.getUserEmail())
                    .modelId(h.getModelId())
                    .serviceType(h.getServiceType())
                    .inputMode(inputMode)
                    .httpMethod(httpMethod)
                    .requestEndpoint(requestEndpoint)
                    .upstreamName(upstreamName)
                    .upstreamEndpointId(endpointId)
                    .upstreamEndpoint(upstreamEndpoint)
                    .workerTaskId(workerTaskId)
                    .status(h.getStatus())
                    .durationMs(h.getDurationMs())
                    .costCredits(h.getCostCredits())
                    .outputUrl(h.getOutputUrl())
                    .requestParams(requestParams)
                    .requestBody(requestBody)
                    .apiKeyMasked(apiKeyMasked)
                    .upstreamResponse(upstreamResponse)
                    .createdAt(h.getCreatedAt())
                    .completedAt(h.getCompletedAt())
                    .build());
        }
        return result;
    }

    private static boolean needsEnrichment(AiRequestHistory h) {
        return !hasText(h.getInputMode())
                || !hasText(h.getHttpMethod())
                || !hasText(h.getRequestEndpoint())
                || !hasText(h.getUpstreamName())
                || !hasText(h.getUpstreamEndpoint())
                || !hasText(h.getWorkerTaskId())
                || !hasText(h.getRequestParams())
                || !hasText(h.getRequestBody())
                || !hasText(h.getApiKeyMasked())
                || !hasText(h.getUpstreamResponse());
    }

    private static boolean needsEndpointEnrichment(AiRequestHistory h) {
        return !hasText(h.getUpstreamName())
                || !hasText(h.getUpstreamEndpoint())
                || !hasText(h.getHttpMethod())
                || !hasText(h.getApiKeyMasked());
    }

    private static String buildFallbackJobParams(AiRequestHistory history, AiJob job) {
        Map<String, Object> fallback = new LinkedHashMap<>();
        if (hasText(history.getModelId())) fallback.put("model", history.getModelId());
        if (hasText(job.getInputMode())) fallback.put("mode", job.getInputMode());
        if (hasText(job.getPrompt())) fallback.put("prompt", job.getPrompt());
        if (hasText(job.getNegativePrompt())) fallback.put("negativePrompt", job.getNegativePrompt());
        if (hasText(job.getParams())) {
            fallback.put("params", parseJsonOrText(job.getParams()));
        }
        return fallback.isEmpty() ? null : RequestAuditService.toJson(fallback);
    }

    private static String buildFallbackScriptParams(ScriptHistory script) {
        Map<String, Object> fallback = new LinkedHashMap<>();
        if (hasText(script.getModelId())) fallback.put("modelId", script.getModelId());
        if (hasText(script.getProvider())) fallback.put("provider", script.getProvider());
        if (hasText(script.getNarrationStyle())) fallback.put("narrationStyle", script.getNarrationStyle());
        if (hasText(script.getNarrationStyleLabel())) fallback.put("narrationStyleLabel", script.getNarrationStyleLabel());
        if (hasText(script.getLanguage())) fallback.put("language", script.getLanguage());
        if (hasText(script.getCustomStylePrompt())) fallback.put("customStylePrompt", script.getCustomStylePrompt());
        if (hasText(script.getStory())) fallback.put("story", script.getStory());
        return fallback.isEmpty() ? null : RequestAuditService.toJson(fallback);
    }

    private static Object parseJsonOrText(String raw) {
        try {
            JsonNode node = MAPPER.readTree(raw);
            return node != null && !node.isMissingNode() ? node : raw;
        } catch (Exception ex) {
            return raw;
        }
    }

    private static String normalizeFilter(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (hasText(v)) return v;
        }
        return null;
    }
}
