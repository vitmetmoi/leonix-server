package com.example.myapp.features.generator;

import com.example.myapp.features.gateway.AiUpstreamEndpoint;
import com.example.myapp.features.gateway.AiUpstreamEndpointRepository;
import com.example.myapp.features.gateway.UpstreamHttpUtil;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Polls asynchronous upstream AI jobs and transitions them to terminal states. */
@Component
@RequiredArgsConstructor
@Slf4j
public class AiJobPollingScheduler {

    private final AiJobRepository aiJobRepository;
    private final AiUpstreamEndpointRepository upstreamEndpointRepository;
    private final UpstreamHttpUtil upstreamHttpUtil;
    private final AiJobService aiJobService;

    @Scheduled(fixedDelayString = "${app.ai-job.poll-interval-ms:4000}")
    public void pollActiveJobs() {
        List<AiJob> jobs = aiJobRepository.findByStatusInAndWorkerTaskIdIsNotNull(
                List.of("QUEUED", "PROCESSING"));
        for (AiJob job : jobs) {
            try {
                pollOne(job);
            } catch (Exception ex) {
                // A single bad node must not terminate the scheduled loop for all users.
                log.warn("Polling failed for job {}: {}", job.getJobUuid(), ex.getMessage());
            }
        }
    }

    /** Poll a single queued/processing job immediately (used by synchronous TTS callers). */
    public void pollJobByUuid(String jobUuid) {
        if (jobUuid == null || jobUuid.isBlank()) {
            return;
        }
        AiJob job = aiJobRepository.findByJobUuid(jobUuid).orElse(null);
        if (job == null) {
            return;
        }
        if (!"QUEUED".equals(job.getStatus()) && !"PROCESSING".equals(job.getStatus())) {
            return;
        }
        pollOne(job);
    }

    private void pollOne(AiJob job) {
        if (job.getUpstreamEndpointId() == null || job.getWorkerTaskId() == null) {
            return;
        }

        AiUpstreamEndpoint endpoint = upstreamEndpointRepository.findById(job.getUpstreamEndpointId()).orElse(null);
        if (endpoint == null || endpoint.getPollingUrlTemplate() == null || endpoint.getPollingUrlTemplate().isBlank()) {
            return;
        }

        Map<String, Object> params = new HashMap<>();
        params.put("TASK_ID", job.getWorkerTaskId());
        params.put("task_id", job.getWorkerTaskId());
        params.put("JOB_ID", job.getWorkerTaskId());
        params.put("job_id", job.getWorkerTaskId());
        JsonNode root = upstreamHttpUtil.executePoll(endpoint, job.getWorkerTaskId(), params);

        String status = upstreamHttpUtil.resolvePollMapping(endpoint, root, "status");
        String outputUrl = upstreamHttpUtil.resolvePollMapping(endpoint, root, "output_url");
        String progressRaw = upstreamHttpUtil.resolvePollMapping(endpoint, root, "progress");
        String transcriptSrt = resolveOptionalText(endpoint, root, "transcript_srt", "transcriptSrt");
        String errorText = resolveOptionalText(endpoint, root, "error", "error");
        String expiredText = resolveOptionalText(endpoint, root, "expired", "expired");

        if (transcriptSrt != null && !transcriptSrt.isBlank()) {
            job.setTranscriptSrt(transcriptSrt);
        }

        Integer progress = parseInt(progressRaw);
        if (progress != null) {
            job.setProgress(Math.max(0, Math.min(100, progress)));
            aiJobRepository.save(job);
        }

        if (isFailure(status)) {
            String reason = (errorText != null && !errorText.isBlank())
                    ? errorText
                    : "Upstream returned status: " + status;
            aiJobService.finalizeFailedJob(job.getId(), reason);
        } else if (isComplete(status)) {
            if ("true".equalsIgnoreCase(expiredText)) {
                aiJobService.finalizeFailedJob(job.getId(), "Upstream output media expired before download.");
                return;
            }
            if (outputUrl != null && !outputUrl.isBlank()) {
                outputUrl = normalizeOutputUrl(outputUrl, endpoint.getEndpointUrl());
                if (transcriptSrt != null && !transcriptSrt.isBlank()) {
                    job.setTranscriptSrt(transcriptSrt);
                    aiJobRepository.save(job);
                }
                String pollResponseJson = (root != null && !root.isNull()) ? root.toString() : null;
                aiJobService.finalizeCompletedJob(job.getId(), outputUrl, pollResponseJson);
            } else {
                log.debug("Job {} reports completion without output URL; waiting for next poll", job.getJobUuid());
            }
        } else if (status != null && !status.isBlank()) {
            job.setStatus("PROCESSING");
            aiJobRepository.save(job);
        }
    }

    private String resolveOptionalText(AiUpstreamEndpoint endpoint, JsonNode root, String mappingKey, String jobFallbackField) {
        String mapped = upstreamHttpUtil.resolvePollMapping(endpoint, root, mappingKey);
        if (mapped != null && !mapped.isBlank()) {
            return mapped;
        }
        if (root != null && root.has("job") && root.get("job").isObject()) {
            JsonNode n = root.get("job").get(jobFallbackField);
            if (n != null && !n.isNull()) {
                return n.isTextual() ? n.asText() : n.toString();
            }
        }
        return null;
    }

    private String normalizeOutputUrl(String outputUrl, String endpointUrl) {
        if (outputUrl == null || outputUrl.isBlank() || outputUrl.startsWith("http://") || outputUrl.startsWith("https://")) {
            return outputUrl;
        }
        try {
            URI base = URI.create(endpointUrl);
            String path = outputUrl.startsWith("/") ? outputUrl : "/" + outputUrl;
            return new URI(base.getScheme(), base.getAuthority(), path, null, null).toString();
        } catch (Exception ex) {
            log.warn("Could not normalize upstream output URL '{}': {}", outputUrl, ex.getMessage());
            return outputUrl;
        }
    }

    private boolean isComplete(String status) {
        if (status == null) return false;
        return List.of("COMPLETED", "SUCCEEDED", "SUCCESS", "DONE", "FINISHED").stream()
                .anyMatch(v -> v.equalsIgnoreCase(status));
    }

    private boolean isFailure(String status) {
        if (status == null) return false;
        return List.of("FAILED", "FAILURE", "ERROR", "CANCELLED", "CANCELED").stream()
                .anyMatch(v -> v.equalsIgnoreCase(status));
    }

    private Integer parseInt(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return (int) Double.parseDouble(value.replace("%", ""));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
