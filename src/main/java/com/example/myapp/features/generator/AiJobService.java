package com.example.myapp.features.generator;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.generator.dto.*;

import java.math.BigDecimal;
import java.util.List;

public interface AiJobService {
    AiJobResponse createVideoJob(User user, CreateVideoJobRequest request);
    AiJobResponse createImageJob(User user, CreateImageJobRequest request);
    AiJobResponse createVoiceJob(User user, CreateVoiceJobRequest request);
    List<AiJobResponse> listJobs(User user, String serviceType, String status, int limit);
    List<AiJobResponse> getQueue(User user, String serviceType, int limit);
    AiJobResponse getJob(User user, String jobUuid);
    void deleteJob(User user, String jobUuid);
    void batchDeleteJobs(User user, List<String> jobUuids);

    /**
     * Idempotently finalize an asynchronous job as COMPLETED: download the upstream output locally,
     * settle the reserved credits once and create the media asset.
     */
    void finalizeCompletedJob(Long jobId, String outputUrl);

    default void finalizeCompletedJob(Long jobId, String outputUrl, String upstreamPollResponse) {
        finalizeCompletedJob(jobId, outputUrl);
    }

    /**
     * Idempotently finalize an asynchronous job as FAILED and refund the reserved credits.
     */
    void finalizeFailedJob(Long jobId, String errorMessage);

    /**
     * Record an already-rendered local FFmpeg audio/video asset as a COMPLETED AiJob + MediaAsset
     * (credits are already reserved/settled by the caller's underlying synthesis steps).
     */
    AiJobResponse recordCompletedLocalJob(
            User user,
            String serviceType,
            String inputMode,
            String modelId,
            String defaultProvider,
            String prompt,
            String outputMediaUrl,
            String transcriptSrt,
            BigDecimal costCredits
    );
}
