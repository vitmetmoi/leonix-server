package com.example.myapp.features.requestaudit;

import com.example.myapp.features.generator.AiJob;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RequestAuditServiceTest {
    @Mock AiRequestHistoryRepository historyRepository;
    @Mock AiRequestErrorRepository errorRepository;
    @InjectMocks RequestAuditService service;

    @Test
    void recordsReservationErrorWithoutJobEntity() {
        service.recordError("job_test", "user@example.com", "model-x", "VIDEO", "RESERVATION", "Insufficient credits");
        verify(errorRepository).save(argThat(error -> "job_test".equals(error.getJobUuid())
                && "RESERVATION".equals(error.getStage())
                && "Insufficient credits".equals(error.getErrorMessage())));
    }

    @Test
    void recordsDetailedErrorWithMaskedApiKey() {
        service.recordErrorDetails("job_detail", "user@example.com", "model-x", "VIDEO", "DISPATCH",
                "Upstream failed", "{\"duration\":5}", "{\"prompt\":\"hello\"}",
                "sk-live-secret", "{\"error\":\"bad request\"}", "https://upstream.test/jobs");
        verify(errorRepository).save(argThat(error -> "sk-l****cret".equals(error.getApiKeyMasked())
                && "{\"duration\":5}".equals(error.getRequestParams())
                && "https://upstream.test/jobs".equals(error.getUpstreamEndpoint())));
    }

    @Test
    void recordsJobErrorWithJobMetadata() {
        AiJob job = AiJob.builder().jobUuid("job_test").serviceType("VIDEO").build();
        service.recordError(job, "DISPATCH", "Upstream unavailable");
        verify(errorRepository).save(argThat(error -> "job_test".equals(error.getJobUuid())
                && "DISPATCH".equals(error.getStage())));
    }
}
