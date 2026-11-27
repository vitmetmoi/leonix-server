package com.example.myapp.features.generator;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.generator.dto.*;

import java.util.List;

public interface AiJobService {
    AiJobResponse createVideoJob(User user, CreateVideoJobRequest request);
    AiJobResponse createImageJob(User user, CreateImageJobRequest request);
    AiJobResponse createVoiceJob(User user, CreateVoiceJobRequest request);
    List<AiJobResponse> listJobs(User user, String serviceType, String status, int limit);
    AiJobResponse getJob(User user, String jobUuid);
    void deleteJob(User user, String jobUuid);
    void batchDeleteJobs(User user, List<String> jobUuids);

    /**
     * Idempotently finalize an asynchronous job as COMPLETED: download the upstream output locally,
     * settle the reserved credits once and create the media asset.
     */
    void finalizeCompletedJob(Long jobId, String outputUrl);

    /**
     * Idempotently finalize an asynchronous job as FAILED and refund the reserved credits.
     */
    void finalizeFailedJob(Long jobId, String errorMessage);
}
