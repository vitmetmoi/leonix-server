package com.example.myapp.features.requestaudit;

import com.example.myapp.features.generator.AiJob;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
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

    @Transactional
    public void recordError(AiJob job, String stage, String message) {
        errorRepository.save(AiRequestError.builder().jobUuid(job != null ? job.getJobUuid() : null)
                .userEmail(job != null && job.getUser() != null ? job.getUser().getEmail() : null)
                .modelId(job != null && job.getModel() != null ? job.getModel().getId() : null)
                .serviceType(job != null ? job.getServiceType() : null).stage(stage)
                .errorMessage(message).failedAt(LocalDateTime.now()).build());
    }
}
