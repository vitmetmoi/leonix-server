package com.example.myapp.features.requestaudit;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.gateway.AiModel;
import com.example.myapp.features.generator.AiJob;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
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
        verify(errorRepository).saveAndFlush(argThat(error -> "job_test".equals(error.getJobUuid())
                && "RESERVATION".equals(error.getStage())
                && "Insufficient credits".equals(error.getErrorMessage())));
    }

    @Test
    void recordsDetailedErrorWithMaskedApiKey() {
        service.recordErrorDetails("job_detail", "user@example.com", "model-x", "VIDEO", "DISPATCH",
                "Upstream failed", "{\"duration\":5}", "{\"prompt\":\"hello\"}",
                "sk-live-secret", "{\"error\":\"bad request\"}", "https://upstream.test/jobs");
        verify(errorRepository).saveAndFlush(argThat(error -> "sk-l****cret".equals(error.getApiKeyMasked())
                && "{\"duration\":5}".equals(error.getRequestParams())
                && "https://upstream.test/jobs".equals(error.getUpstreamEndpoint())));
    }

    @Test
    void recordsJobErrorWithJobMetadata() {
        AiJob job = AiJob.builder().jobUuid("job_test").serviceType("VIDEO").build();
        service.recordError(job, "DISPATCH", "Upstream unavailable");
        verify(errorRepository).saveAndFlush(argThat(error -> "job_test".equals(error.getJobUuid())
                && "DISPATCH".equals(error.getStage())));
    }

    @Test
    void recordsSuccessWithFullRequestDetails() {
        LocalDateTime created = LocalDateTime.now().minusSeconds(3);
        LocalDateTime finished = LocalDateTime.now();
        User user = User.builder().id(1L).email("creator@example.com").build();
        AiModel model = AiModel.builder().id("grok-video-3").name("Grok Video 3").build();
        AiJob job = AiJob.builder()
                .jobUuid("job_ok_1")
                .user(user)
                .model(model)
                .serviceType("VIDEO")
                .inputMode("t2v")
                .httpMethod("POST")
                .requestEndpoint("POST /api/jobs/video")
                .upstreamName("Jenca Primary")
                .upstreamEndpointId(12L)
                .upstreamEndpoint("https://api.upstream.test/v1/videos")
                .workerTaskId("task_999")
                .status("COMPLETED")
                .costCredits(new BigDecimal("504.00"))
                .requestParams("{\"model\":\"grok-video-3\",\"mode\":\"t2v\"}")
                .requestBody("{\"prompt\":\"ocean waves\"}")
                .apiKeyMasked("sk-l****cret")
                .upstreamResponse("{\"status\":\"COMPLETED\"}")
                .createdAt(created)
                .finishedAt(finished)
                .build();

        when(historyRepository.findByJobUuid("job_ok_1")).thenReturn(Optional.empty());

        service.recordSuccess(job, "/uploads/media/out.mp4");

        verify(historyRepository).save(argThat(h ->
                "job_ok_1".equals(h.getJobUuid())
                        && "creator@example.com".equals(h.getUserEmail())
                        && "grok-video-3".equals(h.getModelId())
                        && "t2v".equals(h.getInputMode())
                        && "POST".equals(h.getHttpMethod())
                        && "POST /api/jobs/video".equals(h.getRequestEndpoint())
                        && "Jenca Primary".equals(h.getUpstreamName())
                        && Long.valueOf(12L).equals(h.getUpstreamEndpointId())
                        && "https://api.upstream.test/v1/videos".equals(h.getUpstreamEndpoint())
                        && "task_999".equals(h.getWorkerTaskId())
                        && "{\"model\":\"grok-video-3\",\"mode\":\"t2v\"}".equals(h.getRequestParams())
                        && "{\"prompt\":\"ocean waves\"}".equals(h.getRequestBody())
                        && "sk-l****cret".equals(h.getApiKeyMasked())
                        && "{\"status\":\"COMPLETED\"}".equals(h.getUpstreamResponse())
                        && "/uploads/media/out.mp4".equals(h.getOutputUrl())
        ));
    }

    @Test
    void sanitizesApiKeyAndMergesDispatchWithPollResponse() {
        String sanitized = RequestAuditService.sanitizeWithApiKey(
                "https://api.example.test/v1/gen?key=AIzaSecretKey1234",
                "AIzaSecretKey1234"
        );
        assertEquals("https://api.example.test/v1/gen?key=AIza****1234", sanitized);

        String merged = RequestAuditService.mergeUpstreamResponses(
                "{\"jobId\":\"task_1\",\"status\":\"QUEUED\"}",
                "{\"status\":\"COMPLETED\",\"outputUrl\":\"https://cdn.test/video.mp4\"}"
        );
        assertNotNull(merged);
        assertTrue(merged.contains("\"dispatch\""));
        assertTrue(merged.contains("\"poll\""));
        assertTrue(merged.contains("task_1"));
        assertTrue(merged.contains("https://cdn.test/video.mp4"));
    }
}
