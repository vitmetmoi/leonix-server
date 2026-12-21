package com.example.myapp.features.requestaudit;

import com.example.myapp.features.generator.AiJob;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class RequestAuditService {
    private static final int MAX_PAYLOAD_LENGTH = 65_000;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final AiRequestHistoryRepository historyRepository;
    private final AiRequestErrorRepository errorRepository;

    @Transactional
    public void recordSuccess(AiJob job, String outputUrl) {
        if (job == null || historyRepository.findByJobUuid(job.getJobUuid()).isPresent()) return;
        LocalDateTime created = job.getCreatedAt() != null ? job.getCreatedAt() : LocalDateTime.now();
        LocalDateTime completed = job.getFinishedAt() != null ? job.getFinishedAt() : LocalDateTime.now();
        long durationMs = Math.max(0L, Duration.between(created, completed).toMillis());
        historyRepository.save(AiRequestHistory.builder()
                .jobUuid(job.getJobUuid())
                .userEmail(job.getUser() != null ? job.getUser().getEmail() : null)
                .modelId(job.getModel() != null ? job.getModel().getId() : null)
                .serviceType(job.getServiceType())
                .inputMode(truncate(job.getInputMode(), 40))
                .httpMethod(truncate(job.getHttpMethod(), 16))
                .requestEndpoint(truncate(job.getRequestEndpoint(), 500))
                .upstreamName(truncate(job.getUpstreamName(), 255))
                .upstreamEndpointId(job.getUpstreamEndpointId())
                .upstreamEndpoint(truncate(job.getUpstreamEndpoint(), 500))
                .workerTaskId(truncate(job.getWorkerTaskId(), 120))
                .status(job.getStatus())
                .durationMs(durationMs)
                .costCredits(job.getCostCredits())
                .outputUrl(truncate(outputUrl, 500))
                .requestParams(redact(job.getRequestParams()))
                .requestBody(redact(job.getRequestBody()))
                .apiKeyMasked(truncate(job.getApiKeyMasked(), 32))
                .upstreamResponse(redact(job.getUpstreamResponse()))
                .createdAt(created)
                .completedAt(completed)
                .build());
    }

    @Transactional
    public void recordScriptSuccess(
            String requestUuid,
            String userEmail,
            String modelId,
            String inputMode,
            String httpMethod,
            String requestEndpoint,
            String upstreamName,
            String upstreamEndpoint,
            String requestParams,
            String requestBody,
            String apiKeyMasked,
            String upstreamResponse,
            long durationMs,
            BigDecimal costCredits,
            LocalDateTime createdAt,
            LocalDateTime completedAt
    ) {
        if (requestUuid == null || historyRepository.findByJobUuid(requestUuid).isPresent()) return;
        LocalDateTime safeCreated = createdAt != null ? createdAt : LocalDateTime.now();
        LocalDateTime safeCompleted = completedAt != null ? completedAt : LocalDateTime.now();
        historyRepository.save(AiRequestHistory.builder()
                .jobUuid(requestUuid)
                .userEmail(userEmail)
                .modelId(modelId)
                .serviceType("SCRIPT")
                .inputMode(truncate(inputMode, 40))
                .httpMethod(truncate(httpMethod, 16))
                .requestEndpoint(truncate(requestEndpoint, 500))
                .upstreamName(truncate(upstreamName, 255))
                .upstreamEndpoint(truncate(upstreamEndpoint, 500))
                .status("COMPLETED")
                .durationMs(Math.max(0L, durationMs))
                .costCredits(costCredits)
                .requestParams(truncateLarge(requestParams))
                .requestBody(truncateLarge(requestBody))
                .apiKeyMasked(truncate(apiKeyMasked, 120))
                .upstreamResponse(truncateLarge(upstreamResponse))
                .createdAt(safeCreated)
                .completedAt(safeCompleted)
                .build());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordError(AiJob job, String stage, String message) {
        recordErrorDetails(job, stage, message, null, null, null, null, null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordErrorDetails(AiJob job, String stage, String message, String requestParams,
                                   String requestBody, String apiKey, String upstreamResponse, String upstreamEndpoint) {
        saveError(job != null ? job.getJobUuid() : null,
                job != null && job.getUser() != null ? job.getUser().getEmail() : null,
                job != null && job.getModel() != null ? job.getModel().getId() : null,
                job != null ? job.getServiceType() : null,
                job != null ? job.getUpstreamName() : null,
                stage, message, requestParams, requestBody,
                maskApiKey(apiKey), upstreamResponse, upstreamEndpoint);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordErrorDetailsMasked(AiJob job, String stage, String message, String upstreamName,
                                         String requestParams, String requestBody, String apiKeyMasked,
                                         String upstreamResponse, String upstreamEndpoint) {
        recordErrorDetailsMasked(
                job != null ? job.getJobUuid() : null,
                job != null && job.getUser() != null ? job.getUser().getEmail() : null,
                job != null && job.getModel() != null ? job.getModel().getId() : null,
                job != null ? job.getServiceType() : null,
                upstreamName != null ? upstreamName : (job != null ? job.getUpstreamName() : null),
                stage, message, requestParams, requestBody,
                apiKeyMasked, upstreamResponse, upstreamEndpoint);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordErrorDetailsMasked(String jobUuid, String userEmail, String modelId, String serviceType,
                                         String upstreamName, String stage, String message, String requestParams,
                                         String requestBody, String apiKeyMasked, String upstreamResponse,
                                         String upstreamEndpoint) {
        saveError(jobUuid, userEmail, modelId, serviceType, upstreamName, stage, message,
                requestParams, requestBody, apiKeyMasked, upstreamResponse, upstreamEndpoint);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordError(String jobUuid, String userEmail, String modelId, String serviceType, String stage, String message) {
        // Default console logging shows INFO+, so emit diagnostics at WARN to stay visible.
        log.warn("Request audit error: jobUuid={}, user={}, model={}, serviceType={}, stage={}, message={}",
                jobUuid, userEmail, modelId, serviceType, stage, message);
        saveError(jobUuid, userEmail, modelId, serviceType, stage, message);
    }

    private void saveError(String jobUuid, String userEmail, String modelId, String serviceType, String stage, String message) {
        saveError(jobUuid, userEmail, modelId, serviceType, null, stage, message, null, null, null, null, null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordErrorDetails(String jobUuid, String userEmail, String modelId, String serviceType,
                                   String stage, String message, String requestParams, String requestBody,
                                   String apiKey, String upstreamResponse, String upstreamEndpoint) {
        saveError(jobUuid, userEmail, modelId, serviceType, null, stage, message, requestParams, requestBody,
                maskApiKey(apiKey), upstreamResponse, upstreamEndpoint);
    }

    private void saveError(String jobUuid, String userEmail, String modelId, String serviceType, String upstreamName,
                           String stage, String message, String requestParams, String requestBody, String apiKeyMasked,
                           String upstreamResponse, String upstreamEndpoint) {
        errorRepository.saveAndFlush(AiRequestError.builder()
                .jobUuid(jobUuid)
                .userEmail(userEmail)
                .modelId(modelId)
                .serviceType(serviceType)
                .upstreamName(truncate(upstreamName, 255))
                .stage(stage)
                .errorMessage(redact(message))
                .requestParams(redact(requestParams))
                .requestBody(redact(requestBody))
                .apiKeyMasked(truncate(apiKeyMasked, 32))
                .upstreamResponse(redact(upstreamResponse))
                .upstreamEndpoint(redact(upstreamEndpoint))
                .failedAt(LocalDateTime.now())
                .build());
    }

    public static String maskApiKey(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) return null;
        String trimmed = apiKey.trim();
        if (trimmed.length() <= 8) return "****";
        return trimmed.substring(0, 4) + "****" + trimmed.substring(trimmed.length() - 4);
    }

    public static String sanitizeWithApiKey(String text, String rawApiKey) {
        if (text == null) return null;
        if (rawApiKey == null || rawApiKey.isBlank()) return text;
        String trimmedKey = rawApiKey.trim();
        String masked = maskApiKey(trimmedKey);
        return masked != null ? text.replace(trimmedKey, masked) : text;
    }

    public static String resolveCurrentRequestEndpoint() {
        try {
            RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
            if (attrs instanceof ServletRequestAttributes sra) {
                HttpServletRequest req = sra.getRequest();
                String method = req.getMethod();
                String uri = req.getRequestURI();
                String query = req.getQueryString();
                if (uri == null || uri.isBlank()) return null;
                String full = (query != null && !query.isBlank()) ? uri + "?" + query : uri;
                return (method != null && !method.isBlank()) ? method + " " + full : full;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static String toJson(Object value) {
        if (value == null) return null;
        if (value instanceof String s) return s;
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception ex) {
            return value.toString();
        }
    }

    public static String mergeUpstreamResponses(String dispatchResponse, String pollResponse) {
        if (pollResponse == null || pollResponse.isBlank()) return dispatchResponse;
        if (dispatchResponse == null || dispatchResponse.isBlank()) return pollResponse;
        Map<String, Object> combined = new LinkedHashMap<>();
        combined.put("dispatch", parseJsonOrText(dispatchResponse));
        combined.put("poll", parseJsonOrText(pollResponse));
        return toJson(combined);
    }

    private static Object parseJsonOrText(String raw) {
        try {
            JsonNode node = MAPPER.readTree(raw);
            return node != null && !node.isMissingNode() ? node : raw;
        } catch (Exception ex) {
            return raw;
        }
    }

    public static String truncate(String value, int maxLength) {
        if (value == null) return null;
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private static String redact(String value) {
        if (value == null || value.isBlank()) return value;
        String redacted = value.replaceAll("(?i)(\\\"?(?:api[_-]?key|authorization|token|password|secret)\\\"?\\s*[:=]\\s*\\\")([^\\\"]+)(\\\")", "$1$3[REDACTED]$3");
        return truncateLarge(redacted);
    }

    public static String truncateLarge(String value) {
        if (value == null) return null;
        if (value.length() <= MAX_PAYLOAD_LENGTH) return value;
        return value.substring(0, MAX_PAYLOAD_LENGTH) + "\n... [truncated]";
    }
}
