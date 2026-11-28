package com.example.myapp.features.requestaudit;

import com.example.myapp.features.generator.AiJob;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class RequestAuditService {
    private final AiRequestHistoryRepository historyRepository;
    private final AiRequestErrorRepository errorRepository;

    @Transactional
    public void recordSuccess(AiJob job, String outputUrl) {
        if (job == null || historyRepository.findByJobUuid(job.getJobUuid()).isPresent()) return;
        LocalDateTime completed = job.getFinishedAt() != null ? job.getFinishedAt() : LocalDateTime.now();
        historyRepository.save(AiRequestHistory.builder()
                .jobUuid(job.getJobUuid()).userEmail(job.getUser() != null ? job.getUser().getEmail() : null)
                .modelId(job.getModel() != null ? job.getModel().getId() : null).serviceType(job.getServiceType())
                .upstreamEndpointId(job.getUpstreamEndpointId()).status(job.getStatus())
                .durationMs(Duration.between(job.getCreatedAt(), completed).toMillis()).costCredits(job.getCostCredits())
                .outputUrl(outputUrl).createdAt(job.getCreatedAt()).completedAt(completed).build());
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
                job != null ? job.getServiceType() : null, stage, message, requestParams, requestBody,
                maskApiKey(apiKey), upstreamResponse, upstreamEndpoint);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordError(String jobUuid, String userEmail, String modelId, String serviceType, String stage, String message) {
        // Default console logging shows INFO+, so emit diagnostics at WARN to stay visible.
        log.warn("Request audit error: jobUuid={}, user={}, model={}, serviceType={}, stage={}, message={}",
                jobUuid, userEmail, modelId, serviceType, stage, message);
        saveError(jobUuid, userEmail, modelId, serviceType, stage, message);
    }

    private void saveError(String jobUuid, String userEmail, String modelId, String serviceType, String stage, String message) {
        saveError(jobUuid, userEmail, modelId, serviceType, stage, message, null, null, null, null, null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordErrorDetails(String jobUuid, String userEmail, String modelId, String serviceType,
                                   String stage, String message, String requestParams, String requestBody,
                                   String apiKey, String upstreamResponse, String upstreamEndpoint) {
        saveError(jobUuid, userEmail, modelId, serviceType, stage, message, requestParams, requestBody,
                maskApiKey(apiKey), upstreamResponse, upstreamEndpoint);
    }

    private void saveError(String jobUuid, String userEmail, String modelId, String serviceType, String stage,
                           String message, String requestParams, String requestBody, String apiKeyMasked,
                           String upstreamResponse, String upstreamEndpoint) {
        errorRepository.save(AiRequestError.builder().jobUuid(jobUuid).userEmail(userEmail).modelId(modelId)
                .serviceType(serviceType).stage(stage).errorMessage(message).requestParams(requestParams)
                .requestBody(requestBody).apiKeyMasked(apiKeyMasked).upstreamResponse(upstreamResponse)
                .upstreamEndpoint(upstreamEndpoint).failedAt(LocalDateTime.now()).build());
    }

    private String maskApiKey(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) return null;
        if (apiKey.length() <= 8) return "****";
        return apiKey.substring(0, 4) + "****" + apiKey.substring(apiKey.length() - 4);
    }
}
