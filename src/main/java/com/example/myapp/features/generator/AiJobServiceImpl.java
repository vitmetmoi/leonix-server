package com.example.myapp.features.generator;

import com.example.myapp.exception.PublicErrorMessages;
import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.gateway.AiGatewayService;
import com.example.myapp.features.gateway.AiModel;
import com.example.myapp.features.gateway.AiModelRepository;
import com.example.myapp.features.gateway.AiProvider;
import com.example.myapp.features.gateway.AiProviderRepository;
import com.example.myapp.features.gateway.VoiceModelHelper;
import com.example.myapp.features.gateway.dto.UpstreamExecutionResult;
import com.example.myapp.features.generator.dto.*;
import com.example.myapp.features.library.MediaAsset;
import com.example.myapp.features.library.MediaAssetRepository;
import com.example.myapp.features.upload.PublicMediaUrlResolver;
import com.example.myapp.features.wallet.WalletService;
import com.example.myapp.features.workspace.Project;
import com.example.myapp.features.workspace.ProjectRepository;
import com.example.myapp.features.requestaudit.RequestAuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiJobServiceImpl implements AiJobService {

    private final AiJobRepository aiJobRepository;
    private final JobReferenceMediaRepository jobReferenceMediaRepository;
    private final AiModelRepository aiModelRepository;
    private final AiProviderRepository aiProviderRepository;
    private final ProjectRepository projectRepository;
    private final WalletService walletService;
    private final AiGatewayService aiGatewayService;
    private final MediaAssetRepository mediaAssetRepository;
    private final JobMediaService jobMediaService;
    private final RequestAuditService requestAuditService;
    private final ApplicationEventPublisher eventPublisher;

    @Autowired(required = false)
    private PlatformTransactionManager transactionManager;

    @Autowired(required = false)
    private PublicMediaUrlResolver publicMediaUrlResolver;

    void setPublicMediaUrlResolver(PublicMediaUrlResolver publicMediaUrlResolver) {
        this.publicMediaUrlResolver = publicMediaUrlResolver;
    }

    private record PreparedJob(
            Long jobId,
            String jobUuid,
            String modelId,
            BigDecimal cost,
            Map<String, Object> dispatchParams,
            String requestEndpoint,
            String cleanRequestParamsJson,
            Long projectId
    ) {}

    private <T> T inTx(java.util.function.Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        return new TransactionTemplate(transactionManager).execute(status -> action.get());
    }

    @Override
    public AiJobResponse createVideoJob(User user, CreateVideoJobRequest request) {
        validateReferenceMediaUrls(request.getReferenceImages(), request.getDrivingVideoUrl());
        String jobUuid = "job_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String requestEndpoint = RequestAuditService.resolveCurrentRequestEndpoint();
        log.info("Creating video job {} for user {}", jobUuid, user.getEmail());

        PreparedJob prepared = inTx(() -> {
            AiModel model = getOrRegisterModel(request.getModel(), "VIDEO", "xai");
            Project project = getProjectIfPresent(request.getProjectId(), user);
            BigDecimal cost = aiGatewayService.calculatePrice(
                    model.getId(), request.getMode(), request.getResolution(), request.getDuration(), null);

            reserveCreditsSafely(user, cost, jobUuid, model, "VIDEO");

            String cleanRequestParamsJson = buildCleanVideoParamsJson(model.getId(), request);
            AiJob job = AiJob.builder()
                    .jobUuid(jobUuid)
                    .user(user)
                    .project(project)
                    .model(model)
                    .serviceType("VIDEO")
                    .inputMode(request.getMode())
                    .prompt(request.getPrompt())
                    .negativePrompt(request.getNegativePrompt())
                    .params(String.format("{\"duration\":\"%s\",\"resolution\":\"%s\",\"aspectRatio\":\"%s\"}",
                            request.getDuration(), request.getResolution(), request.getAspectRatio()))
                    .requestEndpoint(RequestAuditService.truncate(requestEndpoint, 500))
                    .requestParams(RequestAuditService.truncateLarge(cleanRequestParamsJson))
                    .status("PROCESSING")
                    .progress(25)
                    .costCredits(cost)
                    .build();

            AiJob savedJob = aiJobRepository.save(job);
            if (request.getReferenceImages() != null) {
                for (String refUrl : request.getReferenceImages()) {
                    jobReferenceMediaRepository.save(JobReferenceMedia.builder()
                            .job(savedJob)
                            .mediaType("STYLE_REFERENCE")
                            .fileUrl(refUrl)
                            .build());
                }
            }
            if (request.getDrivingVideoUrl() != null && !request.getDrivingVideoUrl().isBlank()) {
                jobReferenceMediaRepository.save(JobReferenceMedia.builder()
                        .job(savedJob)
                        .mediaType("DRIVING_VIDEO")
                        .fileUrl(request.getDrivingVideoUrl().trim())
                        .build());
            }

            Map<String, Object> dispatchParams = buildMediaDispatchParams(
                    model.getId(),
                    request.getPrompt(),
                    request.getMode(),
                    request.getDuration(),
                    request.getResolution(),
                    request.getAspectRatio(),
                    request.getReferenceImages(),
                    request.getDrivingVideoUrl()
            );
            return new PreparedJob(
                    savedJob.getId(),
                    jobUuid,
                    model.getId(),
                    cost,
                    dispatchParams,
                    requestEndpoint,
                    cleanRequestParamsJson,
                    project != null ? project.getId() : null
            );
        });

         UpstreamExecutionResult dispatchResult = dispatchSafely(prepared, request.getMode(), user, "VIDEO");

        return inTx(() -> {
            AiJob savedJob = aiJobRepository.findById(prepared.jobId())
                    .orElseThrow(() -> new ResourceNotFoundException("AiJob", "id", prepared.jobId()));
            Project project = getProjectIfPresent(prepared.projectId(), user);

            if (!dispatchResult.isSuccess()) {
                return handleDispatchFailure(savedJob, user, prepared, dispatchResult);
            }

            applyDispatchAuditMetadata(savedJob, prepared, dispatchResult);

            if (dispatchResult.isAsynchronous()) {
                savedJob.setStatus("PROCESSING");
                savedJob.setProgress(25);
                aiJobRepository.save(savedJob);
                log.info("Video job {} is asynchronous (upstream '{}'), awaiting polling", jobUuid, dispatchResult.getUpstreamName());
                return mapToJobResponse(savedJob);
            }

            String outputUrl = (dispatchResult.getOutputUrl() != null && !dispatchResult.getOutputUrl().isBlank())
                    ? dispatchResult.getOutputUrl()
                    : "/uploads/media/video_" + jobUuid + ".mp4";
            completeJob(savedJob, user, project, "VIDEO", outputUrl, request.getPrompt());
            return mapToJobResponse(savedJob);
        });
    }

    @Override
    public AiJobResponse createImageJob(User user, CreateImageJobRequest request) {
        validateReferenceMediaUrls(request.getReferenceImages(), null);
        String jobUuid = "job_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String requestEndpoint = RequestAuditService.resolveCurrentRequestEndpoint();
        log.info("Creating image job {} for user {}", jobUuid, user.getEmail());

        PreparedJob prepared = inTx(() -> {
            AiModel model = getOrRegisterModel(request.getModel(), "IMAGE", "google");
            Project project = getProjectIfPresent(request.getProjectId(), user);
            BigDecimal cost = aiGatewayService.calculatePrice(
                    model.getId(), request.getMode(), request.getResolution(), null, null);

            reserveCreditsSafely(user, cost, jobUuid, model, "IMAGE");

            String cleanRequestParamsJson = buildCleanImageParamsJson(model.getId(), request);
            AiJob job = AiJob.builder()
                    .jobUuid(jobUuid)
                    .user(user)
                    .project(project)
                    .model(model)
                    .serviceType("IMAGE")
                    .inputMode(request.getMode())
                    .prompt(request.getPrompt())
                    .params(String.format("{\"resolution\":\"%s\",\"aspectRatio\":\"%s\"}",
                            request.getResolution(), request.getAspectRatio()))
                    .requestEndpoint(RequestAuditService.truncate(requestEndpoint, 500))
                    .requestParams(RequestAuditService.truncateLarge(cleanRequestParamsJson))
                    .status("PROCESSING")
                    .progress(50)
                    .costCredits(cost)
                    .build();

            AiJob savedJob = aiJobRepository.save(job);
            if (request.getReferenceImages() != null) {
                for (String refUrl : request.getReferenceImages()) {
                    if (refUrl != null && !refUrl.isBlank()) {
                        jobReferenceMediaRepository.save(JobReferenceMedia.builder()
                                .job(savedJob)
                                .mediaType("STYLE_REFERENCE")
                                .fileUrl(refUrl.trim())
                                .build());
                    }
                }
            }
            Map<String, Object> dispatchParams = buildMediaDispatchParams(
                    model.getId(),
                    request.getPrompt(),
                    request.getMode() != null && !request.getMode().isBlank() ? request.getMode() : "t2i",
                    null,
                    request.getResolution() != null && !request.getResolution().isBlank() ? request.getResolution() : "1k",
                    request.getAspectRatio() != null && !request.getAspectRatio().isBlank() ? request.getAspectRatio() : "1:1",
                    request.getReferenceImages(),
                    null
            );
            return new PreparedJob(
                    savedJob.getId(),
                    jobUuid,
                    model.getId(),
                    cost,
                    dispatchParams,
                    requestEndpoint,
                    cleanRequestParamsJson,
                    project != null ? project.getId() : null
            );
        });

        UpstreamExecutionResult dispatchResult = dispatchSafely(prepared, request.getMode(), user, "IMAGE");

        return inTx(() -> {
            AiJob savedJob = aiJobRepository.findById(prepared.jobId())
                    .orElseThrow(() -> new ResourceNotFoundException("AiJob", "id", prepared.jobId()));
            Project project = getProjectIfPresent(prepared.projectId(), user);

            if (!dispatchResult.isSuccess()) {
                return handleDispatchFailure(savedJob, user, prepared, dispatchResult);
            }

            applyDispatchAuditMetadata(savedJob, prepared, dispatchResult);

            if (dispatchResult.isAsynchronous()) {
                savedJob.setStatus("PROCESSING");
                savedJob.setProgress(dispatchResult.getProgress() != null ? dispatchResult.getProgress() : 25);
                aiJobRepository.save(savedJob);
                log.info("Image job {} is asynchronous (upstream '{}'), awaiting polling", jobUuid, dispatchResult.getUpstreamName());
                return mapToJobResponse(savedJob);
            }

            String outputUrl = (dispatchResult.getOutputUrl() != null && !dispatchResult.getOutputUrl().isBlank())
                    ? dispatchResult.getOutputUrl()
                    : "/uploads/media/img_" + jobUuid + ".png";

            completeJob(savedJob, user, project, "IMAGE", outputUrl, request.getPrompt());
            return mapToJobResponse(savedJob);
        });
    }

    @Override
    public AiJobResponse createVoiceJob(User user, CreateVoiceJobRequest request) {
        String jobUuid = "job_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String requestEndpoint = RequestAuditService.resolveCurrentRequestEndpoint();
        log.info("Creating voice job {} for user {}", jobUuid, user.getEmail());

        PreparedJob prepared = inTx(() -> {
            String defaultProvider = (request.getProvider() != null && !request.getProvider().isBlank())
                    ? request.getProvider().trim().toLowerCase(Locale.ROOT)
                    : "elevenlabs";
            AiModel model = getOrRegisterModel(request.getModel(), "VOICE", defaultProvider);
            String resolvedProvider = VoiceModelHelper.resolveVoiceProvider(model, request.getProvider());
            String requestedLang = (request.getLanguage() != null && !request.getLanguage().isBlank())
                    ? request.getLanguage().trim()
                    : "vi";
            if (!VoiceModelHelper.isLanguageSupported(model.getId(), resolvedProvider, requestedLang)) {
                throw new IllegalArgumentException(VoiceModelHelper.unsupportedLanguageError(
                        model.getName() != null ? model.getName() : model.getId(),
                        resolvedProvider,
                        requestedLang
                ));
            }
            Project project = getProjectIfPresent(request.getProjectId(), user);

            int charCount = request.getText() != null ? request.getText().length() : 0;
            BigDecimal baseCost = aiGatewayService.calculatePrice(model.getId(), "tts", null, null, charCount);
            if (Boolean.TRUE.equals(request.getExportSrt())) {
                baseCost = baseCost.multiply(BigDecimal.valueOf(1.15)); // +15% surcharge for SRT
            }

            reserveCreditsSafely(user, baseCost, jobUuid, model, "VOICE");

            Map<String, Object> dispatchParams = buildVoiceDispatchParams(model, request);
            String cleanRequestParamsJson = buildCleanVoiceParamsJson(model, resolvedProvider, dispatchParams, request);

            AiJob job = AiJob.builder()
                    .jobUuid(jobUuid)
                    .user(user)
                    .project(project)
                    .model(model)
                    .serviceType("VOICE")
                    .inputMode("tts")
                    .prompt(request.getText())
                    .params(String.format("{\"voiceId\":\"%s\",\"language\":\"%s\",\"speed\":%s,\"exportSrt\":%s}",
                            request.getVoiceId(), request.getLanguage(), request.getSpeed(), request.getExportSrt()))
                    .requestEndpoint(RequestAuditService.truncate(requestEndpoint, 500))
                    .requestParams(RequestAuditService.truncateLarge(cleanRequestParamsJson))
                    .status("PROCESSING")
                    .progress(20)
                    .costCredits(baseCost)
                    .build();

            AiJob savedJob = aiJobRepository.save(job);
            return new PreparedJob(
                    savedJob.getId(),
                    jobUuid,
                    model.getId(),
                    baseCost,
                    dispatchParams,
                    requestEndpoint,
                    cleanRequestParamsJson,
                    project != null ? project.getId() : null
            );
        });

        UpstreamExecutionResult dispatchResult = dispatchSafely(prepared, "tts", user, "VOICE");

        return inTx(() -> {
            AiJob savedJob = aiJobRepository.findById(prepared.jobId())
                    .orElseThrow(() -> new ResourceNotFoundException("AiJob", "id", prepared.jobId()));
            Project project = getProjectIfPresent(prepared.projectId(), user);

            if (!dispatchResult.isSuccess()) {
                return handleDispatchFailure(savedJob, user, prepared, dispatchResult);
            }

            applyDispatchAuditMetadata(savedJob, prepared, dispatchResult);
            if (dispatchResult.getTranscriptSrt() != null && !dispatchResult.getTranscriptSrt().isBlank()) {
                savedJob.setTranscriptSrt(dispatchResult.getTranscriptSrt());
            }

            if (dispatchResult.isAsynchronous()) {
                savedJob.setStatus("PROCESSING");
                savedJob.setProgress(dispatchResult.getProgress() != null ? dispatchResult.getProgress() : 10);
                aiJobRepository.save(savedJob);
                log.info("Voice job {} is asynchronous (upstream '{}'), awaiting polling", jobUuid, dispatchResult.getUpstreamName());
                return mapToJobResponse(savedJob);
            }

            String outputUrl = (dispatchResult.getOutputUrl() != null && !dispatchResult.getOutputUrl().isBlank())
                    ? dispatchResult.getOutputUrl()
                    : "/uploads/media/audio_" + jobUuid + ".mp3";
            completeJob(savedJob, user, project, "VOICE", outputUrl, request.getText());
            return mapToJobResponse(savedJob);
        });
    }

    private UpstreamExecutionResult dispatchSafely(PreparedJob prepared, String capabilityCode, User user, String serviceType) {
        try {
            return aiGatewayService.dispatchWithFallback(
                    prepared.modelId(), capabilityCode, prepared.dispatchParams());
        } catch (RuntimeException ex) {
            inTx(() -> {
                AiJob failed = aiJobRepository.findById(prepared.jobId()).orElse(null);
                if (failed != null && !"COMPLETED".equals(failed.getStatus())) {
                    failed.setStatus("FAILED");
                    failed.setErrorMessage(PublicErrorMessages.GENERATION_FAILED);
                    aiJobRepository.save(failed);
                }
                if (prepared.cost() != null && prepared.cost().signum() > 0) {
                    walletService.refundCredits(user, prepared.cost(), prepared.jobUuid());
                }
                return null;
            });
            requestAuditService.recordErrorDetailsMasked(
                    prepared.jobUuid(),
                    user != null ? user.getEmail() : null,
                    prepared.modelId(),
                    "UNKNOWN",
                    null,
                    "DISPATCH",
                    ex.getMessage(),
                    prepared.cleanRequestParamsJson(),
                    prepared.cleanRequestParamsJson(),
                    null,
                    null,
                    null
            );
            throw ex;
        }
    }

    private void applyDispatchAuditMetadata(
            AiJob savedJob,
            PreparedJob prepared,
            UpstreamExecutionResult dispatchResult
    ) {
        String loggedBody = resolveLoggedBody(dispatchResult, prepared.cleanRequestParamsJson());
        savedJob.setWorkerTaskId(dispatchResult.getWorkerTaskId());
        savedJob.setUpstreamEndpointId(dispatchResult.getUpstreamEndpointId());
        savedJob.setRequestEndpoint(RequestAuditService.truncate(prepared.requestEndpoint(), 500));
        savedJob.setUpstreamName(RequestAuditService.truncate(dispatchResult.getUpstreamName(), 255));
        savedJob.setUpstreamEndpoint(RequestAuditService.truncate(dispatchResult.getEndpointUrl(), 500));
        savedJob.setHttpMethod(RequestAuditService.truncate(dispatchResult.getHttpMethod(), 16));
        savedJob.setRequestParams(RequestAuditService.truncateLarge(prepared.cleanRequestParamsJson()));
        savedJob.setRequestBody(RequestAuditService.truncateLarge(loggedBody));
        savedJob.setApiKeyMasked(RequestAuditService.truncate(dispatchResult.getApiKeyMasked(), 120));
        savedJob.setUpstreamResponse(RequestAuditService.truncateLarge(dispatchResult.getRawResponse()));
    }

    private String resolveLoggedBody(UpstreamExecutionResult dispatchResult, String fallbackParamsJson) {
        if (dispatchResult.getRenderedRequestBody() != null && !dispatchResult.getRenderedRequestBody().isBlank()) {
            return dispatchResult.getRenderedRequestBody();
        }
        return fallbackParamsJson;
    }

    private AiJobResponse handleDispatchFailure(
            AiJob savedJob,
            User user,
            PreparedJob prepared,
            UpstreamExecutionResult dispatchResult
    ) {
        log.error("{} generation failed for job {}: {}", savedJob.getServiceType(), savedJob.getJobUuid(), dispatchResult.getErrorMessage());
        savedJob.setStatus("FAILED");
        savedJob.setErrorMessage(dispatchResult.getErrorMessage());
        savedJob.setUpstreamEndpointId(dispatchResult.getUpstreamEndpointId());
        aiJobRepository.save(savedJob);

        walletService.refundCredits(user, prepared.cost(), savedJob.getJobUuid());
        String loggedBody = resolveLoggedBody(dispatchResult, prepared.cleanRequestParamsJson());
        requestAuditService.recordErrorDetailsMasked(
                savedJob.getJobUuid(),
                user != null ? user.getEmail() : null,
                prepared.modelId(),
                savedJob.getServiceType(),
                dispatchResult.getUpstreamName(),
                "DISPATCH",
                dispatchResult.getErrorMessage(),
                prepared.cleanRequestParamsJson(),
                loggedBody,
                dispatchResult.getApiKeyMasked(),
                dispatchResult.getRawResponse(),
                dispatchResult.getEndpointUrl()
        );
        return mapToJobResponse(savedJob);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AiJobResponse> listJobs(User user, String serviceType, String status, int limit) {
        int pageSize = (limit > 0 && limit <= 200) ? limit : 48;
        return aiJobRepository.findJobs(user.getId(), serviceType, status, PageRequest.of(0, pageSize))
                .stream()
                .map(this::mapToJobResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<AiJobResponse> getQueue(User user, String serviceType, int limit) {
        int safeLimit = Math.max(1, Math.min(50, limit));
        String normalizedType = (serviceType != null && !serviceType.isBlank())
                ? serviceType.trim().toUpperCase(Locale.ROOT)
                : null;
        return aiJobRepository.findJobs(user.getId(), normalizedType, null, PageRequest.of(0, safeLimit))
                .stream()
                .map(this::mapToJobResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public AiJobResponse getJob(User user, String jobUuid) {
        AiJob job = aiJobRepository.findByJobUuidAndUserId(jobUuid, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("AiJob", "jobUuid", jobUuid));
        return mapToJobResponse(job);
    }

    @Override
    @Transactional
    public void deleteJob(User user, String jobUuid) {
        AiJob job = aiJobRepository.findByJobUuidAndUserId(jobUuid, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("AiJob", "jobUuid", jobUuid));
        cleanupBeforeDelete(job);
        aiJobRepository.delete(job);
        log.info("Deleted job {} by user {}", jobUuid, user.getEmail());
    }

    @Override
    @Transactional
    public void batchDeleteJobs(User user, List<String> jobUuids) {
        if (jobUuids == null || jobUuids.isEmpty()) return;
        List<AiJob> jobs = aiJobRepository.findByJobUuidInAndUserId(jobUuids, user.getId());
        jobs.forEach(this::cleanupBeforeDelete);
        aiJobRepository.deleteAll(jobs);
        log.info("Batch deleted {} jobs for user {}", jobs.size(), user.getEmail());
    }

    /**
     * Release reserved credits for jobs that never reached a terminal state and remove any
     * locally persisted media file before the job entity is deleted.
     */
    private void cleanupBeforeDelete(AiJob job) {
        String status = job.getStatus();
        if ("QUEUED".equals(status) || "PROCESSING".equals(status)) {
            if (job.getCostCredits() != null && job.getCostCredits().signum() > 0) {
                walletService.refundCredits(job.getUser(), job.getCostCredits(), job.getJobUuid());
            }
        }
        jobMediaService.deleteLocal(job.getOutputMediaUrl());
    }

    @Override
    @Transactional
    public void finalizeCompletedJob(Long jobId, String outputUrl) {
        finalizeCompletedJob(jobId, outputUrl, null);
    }

    @Override
    @Transactional
    public void finalizeCompletedJob(Long jobId, String outputUrl, String upstreamPollResponse) {
        AiJob job = aiJobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("AiJob", "id", jobId));
        if ("COMPLETED".equals(job.getStatus())) {
            return;
        }
        if (outputUrl == null || outputUrl.isBlank()) {
            throw new IllegalArgumentException("Completed upstream job did not include an output URL");
        }
        if (upstreamPollResponse != null && !upstreamPollResponse.isBlank()) {
            String merged = RequestAuditService.mergeUpstreamResponses(job.getUpstreamResponse(), upstreamPollResponse);
            job.setUpstreamResponse(RequestAuditService.truncateLarge(merged));
        }
        completeJob(job, job.getUser(), job.getProject(), job.getServiceType(), outputUrl, job.getPrompt());
    }

    @Override
    @Transactional
    public void finalizeFailedJob(Long jobId, String errorMessage) {
        AiJob job = aiJobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("AiJob", "id", jobId));
        if ("FAILED".equals(job.getStatus()) || "COMPLETED".equals(job.getStatus())) {
            return;
        }
        job.setStatus("FAILED");
        job.setErrorMessage(errorMessage != null && !errorMessage.isBlank() ? errorMessage : "Upstream job failed");
        job.setFinishedAt(LocalDateTime.now());
        aiJobRepository.save(job);
        if (job.getCostCredits() != null && job.getCostCredits().signum() > 0) {
            walletService.refundCredits(job.getUser(), job.getCostCredits(), job.getJobUuid());
        }
    }

    @Override
    @Transactional
    public AiJobResponse recordCompletedLocalJob(
            User user,
            String serviceType,
            String inputMode,
            String modelId,
            String defaultProvider,
            String prompt,
            String outputMediaUrl,
            String transcriptSrt,
            BigDecimal costCredits
    ) {
        if (user == null || outputMediaUrl == null || outputMediaUrl.isBlank()) {
            return null;
        }
        String normService = (serviceType == null || serviceType.isBlank()) ? "VOICE" : serviceType.trim().toUpperCase(Locale.ROOT);
        String safeModelId = (modelId == null || modelId.isBlank()) ? "Leonix Free" : modelId.trim();
        AiModel model = getOrRegisterModel(safeModelId, normService, defaultProvider);
        String jobUuid = "job_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String safePrompt = prompt != null && !prompt.isBlank() ? prompt : ("Generated " + inputMode);

        AiJob job = AiJob.builder()
                .jobUuid(jobUuid)
                .user(user)
                .model(model)
                .serviceType(normService)
                .inputMode(inputMode != null ? inputMode : "tts")
                .prompt(safePrompt.length() > 4000 ? safePrompt.substring(0, 4000) : safePrompt)
                .status("COMPLETED")
                .progress(100)
                .costCredits(costCredits != null ? costCredits : BigDecimal.ZERO)
                .outputMediaUrl(outputMediaUrl)
                .transcriptSrt(transcriptSrt)
                .finishedAt(LocalDateTime.now())
                .build();
        AiJob saved = aiJobRepository.save(job);
        createMediaAsset(user, null, saved, normService, outputMediaUrl, safePrompt);
        return mapToJobResponse(saved);
    }

    /**
     * Finalize a job as COMPLETED: persist the upstream output locally, settle the reserved
     * credits and create the media-library asset. Used by both the synchronous dispatch path and
     * the asynchronous polling scheduler.
     */
    private void completeJob(AiJob savedJob, User user, Project project, String mediaType, String outputUrl, String promptSnippet) {
        String localUrl = jobMediaService.downloadToLocal(outputUrl, savedJob.getJobUuid(), mediaType);
        savedJob.setStatus("COMPLETED");
        savedJob.setProgress(100);
        savedJob.setOutputMediaUrl(localUrl);
        savedJob.setFinishedAt(LocalDateTime.now());
        aiJobRepository.save(savedJob);

        walletService.settleCredits(user, savedJob.getCostCredits(), savedJob.getJobUuid());
        requestAuditService.recordSuccess(savedJob, localUrl);
        createMediaAsset(user, project, savedJob, mediaType, localUrl, promptSnippet);
        eventPublisher.publishEvent(new AiJobCompletedEvent(
                savedJob.getId(),
                savedJob.getJobUuid(),
                mediaType,
                localUrl
        ));
    }

    private void createMediaAsset(User user, Project project, AiJob job, String mediaType, String url, String promptSnippet) {
        String snippet = promptSnippet != null && promptSnippet.length() > 60
                ? promptSnippet.substring(0, 57) + "..."
                : promptSnippet;

        MediaAsset asset = MediaAsset.builder()
                .user(user)
                .project(project)
                .job(job)
                .mediaType(mediaType)
                .url(url)
                .fileName(job.getJobUuid() + ("VIDEO".equals(mediaType) ? ".mp4" : "IMAGE".equals(mediaType) ? ".png" : ".mp3"))
                .isFavorite(false)
                .metadata(String.format("{\"promptSnippet\":\"%s\"}", snippet != null ? snippet.replace("\"", "\\\"") : ""))
                .build();

        mediaAssetRepository.save(asset);
    }

    private AiModel getOrRegisterModel(String modelId, String serviceType, String defaultProvider) {
        if (modelId == null || modelId.isBlank()) {
            throw new IllegalArgumentException("Model is required");
        }
        String cleanId = modelId.trim();
        return aiModelRepository.findById(cleanId)
                .filter(model -> Boolean.TRUE.equals(model.getIsActive()))
                .orElseGet(() -> {
                    if (!"ffmpeg-stitch".equals(cleanId)) {
                        throw new IllegalArgumentException("Unknown or inactive model: " + modelId);
                    }
                    AiProvider provider = aiProviderRepository.findById("leonix-free")
                            .orElseGet(() -> aiProviderRepository.save(AiProvider.builder()
                                    .id("leonix-free")
                                    .name("LeoNix Free")
                                    .serviceTypes("VIDEO")
                                    .isFree(true)
                                    .isActive(true)
                                    .build()));
                    return aiModelRepository.save(AiModel.builder()
                            .id(cleanId)
                            .name("FFmpeg Stitch")
                            .aiProvider(provider)
                            .serviceType("VIDEO")
                            .capabilities("{\"description\":\"Local FFmpeg stitch tool\"}")
                            .isActive(true)
                            .displayOrder(0)
                            .build());
                });
    }

    private void reserveCreditsSafely(User user, BigDecimal amount, String jobUuid, AiModel model, String serviceType) {
        try {
            walletService.reserveCredits(user, amount, jobUuid);
        } catch (RuntimeException ex) {
            // Keep this at WARN so failed request diagnostics are visible with default console logging.
            log.warn("Request audit reservation failure: jobUuid={}, user={}, model={}, serviceType={}, amount={}, providerUrl={}, apiKeyMasked={}, error={}",
                    jobUuid, user != null ? user.getEmail() : null, model != null ? model.getId() : null,
                    serviceType, amount, "not-selected-before-reservation", "not-available-before-reservation", ex.getMessage());
            requestAuditService.recordError(jobUuid, user != null ? user.getEmail() : null,
                    model != null ? model.getId() : null, serviceType, "RESERVATION", ex.getMessage());
            throw ex;
        }
    }

    private String buildCleanVideoParamsJson(String modelId, CreateVideoJobRequest request) {
        Map<String, Object> clean = new LinkedHashMap<>();
        clean.put("model", modelId);
        clean.put("mode", request.getMode());
        clean.put("prompt", request.getPrompt());
        if (request.getNegativePrompt() != null && !request.getNegativePrompt().isBlank()) {
            clean.put("negativePrompt", request.getNegativePrompt());
        }
        clean.put("duration", request.getDuration());
        clean.put("resolution", request.getResolution());
        clean.put("aspectRatio", request.getAspectRatio());
        if (request.getProjectId() != null) {
            clean.put("projectId", request.getProjectId());
        }
        if (request.getReferenceImages() != null && !request.getReferenceImages().isEmpty()) {
            clean.put("referenceImages", resolvePublicMediaUrls(request.getReferenceImages()));
        }
        if (request.getDrivingVideoUrl() != null && !request.getDrivingVideoUrl().isBlank()) {
            clean.put("drivingVideoUrl", resolvePublicMediaUrl(request.getDrivingVideoUrl().trim()));
        }
        return RequestAuditService.toJson(clean);
    }

    private String buildCleanImageParamsJson(String modelId, CreateImageJobRequest request) {
        Map<String, Object> clean = new LinkedHashMap<>();
        clean.put("model", modelId);
        clean.put("mode", request.getMode() != null && !request.getMode().isBlank() ? request.getMode() : "t2i");
        clean.put("prompt", request.getPrompt());
        clean.put("resolution", request.getResolution() != null && !request.getResolution().isBlank() ? request.getResolution() : "1k");
        clean.put("aspectRatio", request.getAspectRatio() != null && !request.getAspectRatio().isBlank() ? request.getAspectRatio() : "1:1");
        if (request.getProjectId() != null) {
            clean.put("projectId", request.getProjectId());
        }
        if (request.getReferenceImages() != null && !request.getReferenceImages().isEmpty()) {
            clean.put("referenceImages", resolvePublicMediaUrls(request.getReferenceImages()));
        }
        return RequestAuditService.toJson(clean);
    }

    private String buildCleanVoiceParamsJson(
            AiModel model,
            String resolvedProvider,
            Map<String, Object> dispatchParams,
            CreateVoiceJobRequest request
    ) {
        Map<String, Object> clean = new LinkedHashMap<>();
        clean.put("provider", resolvedProvider);
        clean.put("model", model.getId());
        if (dispatchParams.get("modelId") != null) {
            clean.put("upstreamModelId", dispatchParams.get("modelId"));
        }
        clean.put("mode", "tts");
        if (request.getVoiceId() != null && !request.getVoiceId().isBlank()) {
            clean.put("voiceId", request.getVoiceId().trim());
        }
        clean.put("language", dispatchParams.get("language"));
        clean.put("speed", dispatchParams.get("speed"));
        clean.put("pitch", dispatchParams.get("pitch"));
        if (request.getEmotion() != null && !request.getEmotion().isBlank()) {
            clean.put("emotion", request.getEmotion().trim());
        }
        clean.put("exportSrt", Boolean.TRUE.equals(request.getExportSrt()));
        if (request.getName() != null && !request.getName().isBlank()) {
            clean.put("name", request.getName().trim());
        }
        if (dispatchParams.get("voiceSettings") instanceof Map<?, ?> settings && !settings.isEmpty()) {
            clean.put("voiceSettings", settings);
        }
        clean.put("text", request.getText());
        if (request.getProjectId() != null) {
            clean.put("projectId", request.getProjectId());
        }
        return RequestAuditService.toJson(clean);
    }

    private Map<String, Object> buildMediaDispatchParams(
            String modelId,
            String prompt,
            String mode,
            String duration,
            String resolution,
            String aspectRatio,
            List<String> referenceImages,
            String drivingVideoUrl
    ) {
        Map<String, Object> params = new HashMap<>();
        String safeMode = mode != null && !mode.isBlank() ? mode : "t2i";
        String safeResolution = resolution != null ? resolution : "";
        String safeAspectRatio = aspectRatio != null ? aspectRatio : "1:1";
        String safeDuration = duration != null ? duration : "";
        List<String> safeRefs = resolvePublicMediaUrls(referenceImages);
        String firstRef = !safeRefs.isEmpty() ? safeRefs.get(0) : "";
        String safeDrivingVideo = drivingVideoUrl != null ? resolvePublicMediaUrl(drivingVideoUrl.trim()) : "";

        params.put("model", modelId);
        params.put("MODEL", modelId);
        params.put("prompt", prompt != null ? prompt : "");
        params.put("PROMPT", prompt != null ? prompt : "");
        params.put("mode", safeMode);
        params.put("MODE", safeMode);
        params.put("duration", safeDuration);
        params.put("DURATION", safeDuration);
        params.put("resolution", safeResolution);
        params.put("RESOLUTION", safeResolution);
        params.put("aspectRatio", safeAspectRatio);
        params.put("ASPECT_RATIO", safeAspectRatio);
        params.put("referenceImages", safeRefs);
        params.put("REFERENCE_IMAGES", safeRefs);
        params.put("referenceImageUrl", firstRef);
        params.put("REFERENCE_IMAGE_URL", firstRef);
        List<String> safeDrivingVideos = safeDrivingVideo.isBlank()
                ? Collections.emptyList()
                : List.of(safeDrivingVideo);
        params.put("drivingVideoUrl", safeDrivingVideo);
        params.put("DRIVING_VIDEO_URL", safeDrivingVideo);
        params.put("referenceVideos", safeDrivingVideos);
        params.put("REFERENCE_VIDEOS", safeDrivingVideos);
        params.put("videoUrl", safeDrivingVideo);
        params.put("VIDEO_URL", safeDrivingVideo);
        params.put("motionVideoUrl", safeDrivingVideo);
        params.put("MOTION_VIDEO_URL", safeDrivingVideo);
        return params;
    }

    private List<String> resolvePublicMediaUrls(List<String> urls) {
        if (urls == null || urls.isEmpty()) {
            return Collections.emptyList();
        }
        if (publicMediaUrlResolver != null) {
            return publicMediaUrlResolver.toPublicUrls(urls);
        }
        List<String> clean = new ArrayList<>(urls.size());
        for (String url : urls) {
            if (url != null && !url.isBlank()) {
                clean.add(url.trim());
            }
        }
        return clean;
    }

    private String resolvePublicMediaUrl(String url) {
        if (url == null || url.isBlank()) {
            return "";
        }
        String trimmed = url.trim();
        return publicMediaUrlResolver != null ? publicMediaUrlResolver.toPublicUrl(trimmed) : trimmed;
    }

    private void validateReferenceMediaUrls(List<String> referenceImages, String drivingVideoUrl) {
        if (referenceImages != null) {
            for (String url : referenceImages) {
                if (url != null && url.trim().toLowerCase(Locale.ROOT).startsWith("blob:")) {
                    throw new IllegalArgumentException(
                            "Ảnh tham chiếu dạng blob: chưa được tải lên máy chủ. Vui lòng chờ tải ảnh xong hoặc chọn lại ảnh."
                    );
                }
            }
        }
        if (drivingVideoUrl != null && drivingVideoUrl.trim().toLowerCase(Locale.ROOT).startsWith("blob:")) {
            throw new IllegalArgumentException(
                    "Video tham chiếu dạng blob: chưa được tải lên máy chủ. Vui lòng tải video lên trước khi gửi."
            );
        }
    }

    private Map<String, Object> buildVoiceDispatchParams(AiModel model, CreateVoiceJobRequest request) {
        Map<String, Object> params = new HashMap<>();
        String resolvedProvider = VoiceModelHelper.resolveVoiceProvider(model, request.getProvider());
        AiProvider providerEntity = model != null && model.getAiProvider() != null
                ? model.getAiProvider()
                : aiProviderRepository.findById(resolvedProvider).orElse(null);

        double sMin = providerEntity != null && providerEntity.getSpeedMin() != null ? providerEntity.getSpeedMin() : 0.5;
        double sMax = providerEntity != null && providerEntity.getSpeedMax() != null ? providerEntity.getSpeedMax() : 2.0;
        double sDef = providerEntity != null && providerEntity.getSpeedDefault() != null ? providerEntity.getSpeedDefault() : 1.0;
        String speedParamName = (providerEntity != null && providerEntity.getSpeedParamName() != null && !providerEntity.getSpeedParamName().isBlank())
                ? providerEntity.getSpeedParamName().trim() : "speed";

        boolean supportsPitch = providerEntity != null && providerEntity.getSupportsPitch() != null
                ? providerEntity.getSupportsPitch()
                : !"elevenlabs".equalsIgnoreCase(resolvedProvider);
        int pMin = providerEntity != null && providerEntity.getPitchMin() != null ? providerEntity.getPitchMin() : -12;
        int pMax = providerEntity != null && providerEntity.getPitchMax() != null ? providerEntity.getPitchMax() : 12;
        int pDef = providerEntity != null && providerEntity.getPitchDefault() != null ? providerEntity.getPitchDefault() : 0;
        String pitchParamName = (providerEntity != null && providerEntity.getPitchParamName() != null && !providerEntity.getPitchParamName().isBlank())
                ? providerEntity.getPitchParamName().trim() : "pitch";

        String upstreamModelId = VoiceModelHelper.resolveUpstreamVoiceModelId(model.getId(), resolvedProvider);
        String safeText = request.getText() != null ? request.getText() : "";
        String safeVoiceId = request.getVoiceId() != null ? request.getVoiceId().trim() : "";
        String safeLang = (request.getLanguage() != null && !request.getLanguage().isBlank())
                ? request.getLanguage().trim()
                : "vi";
        boolean exportTranscript = Boolean.TRUE.equals(request.getExportSrt());

        double rawSpeed = request.getSpeed() != null ? request.getSpeed() : sDef;
        double safeSpeed = Math.max(sMin, Math.min(sMax, rawSpeed));
        int safePitch = supportsPitch
                ? (int) Math.round(Math.max(pMin, Math.min(pMax, request.getPitch() != null ? request.getPitch() : pDef)))
                : 0;
        String safeEmotion = request.getEmotion() != null ? request.getEmotion().trim() : "";
        String safeName = request.getName() != null ? request.getName().trim() : "";

        Map<String, Object> settings = new LinkedHashMap<>();
        if (request.getVoiceSettings() != null) {
            settings.putAll(request.getVoiceSettings());
        }
        if (Math.abs(safeSpeed - 1.0) > 0.001 || !speedParamName.equals("speed")) {
            settings.put(speedParamName, safeSpeed);
        }
        if (supportsPitch && (safePitch != 0 || !pitchParamName.equals("pitch"))) {
            settings.put(pitchParamName, safePitch);
        }
        if (!safeEmotion.isEmpty() && !"None".equalsIgnoreCase(safeEmotion)) {
            settings.put("emotion", safeEmotion);
        }

        params.put("model", model.getId());
        params.put("MODEL", model.getId());
        params.put("modelId", upstreamModelId);
        params.put("MODEL_ID", upstreamModelId);
        params.put("provider", resolvedProvider);
        params.put("PROVIDER", resolvedProvider);
        params.put("text", safeText);
        params.put("TEXT", safeText);
        params.put("prompt", safeText);
        params.put("PROMPT", safeText);
        params.put("voiceId", safeVoiceId);
        params.put("VOICE_ID", safeVoiceId);
        params.put("language", safeLang);
        params.put("LANGUAGE", safeLang);
        params.put("languageCode", safeLang);
        params.put("LANGUAGE_CODE", safeLang);
        params.put("exportTranscript", exportTranscript);
        params.put("EXPORT_TRANSCRIPT", exportTranscript);
        params.put("exportSrt", exportTranscript);
        params.put("EXPORT_SRT", exportTranscript);
        params.put("speed", safeSpeed);
        params.put("SPEED", safeSpeed);
        params.put(speedParamName, safeSpeed);
        params.put("pitch", safePitch);
        params.put("PITCH", safePitch);
        if (supportsPitch) {
            params.put(pitchParamName, safePitch);
        }
        params.put("emotion", safeEmotion);
        params.put("EMOTION", safeEmotion);
        params.put("name", safeName);
        params.put("NAME", safeName);
        params.put("voiceSettings", settings);
        params.put("VOICE_SETTINGS", settings);
        return params;
    }

    private Project getProjectIfPresent(Long projectId, User user) {
        if (projectId == null) return null;
        return projectRepository.findByIdAndUserId(projectId, user.getId()).orElse(null);
    }

    private AiJobResponse mapToJobResponse(AiJob job) {
        List<String> refUrls = (job.getReferenceMediaList() != null)
                ? job.getReferenceMediaList().stream().map(JobReferenceMedia::getFileUrl).collect(Collectors.toList())
                : Collections.emptyList();

        String modelId = job.getModel() != null ? job.getModel().getId() : null;
        String modelName = job.getModel() != null && job.getModel().getName() != null
                ? job.getModel().getName()
                : modelId;
        String outputMedia = job.getOutputMediaUrl();

        return AiJobResponse.builder()
                .id(job.getId())
                .jobUuid(job.getJobUuid())
                .serviceType(job.getServiceType())
                .inputMode(job.getInputMode())
                .modelId(modelId)
                .model(modelName)
                .prompt(job.getPrompt())
                .negativePrompt(job.getNegativePrompt())
                .status(job.getStatus())
                .progress(job.getProgress())
                .costCredits(job.getCostCredits())
                .outputMediaUrl(outputMedia)
                .outputUrl(outputMedia)
                .transcriptSrt(job.getTranscriptSrt())
                .errorMessage("FAILED".equalsIgnoreCase(job.getStatus())
                        ? PublicErrorMessages.GENERATION_FAILED
                        : null)
                .projectId(job.getProject() != null ? job.getProject().getId() : null)
                .projectName(job.getProject() != null ? job.getProject().getName() : null)
                .referenceMediaUrls(refUrls)
                .createdAt(job.getCreatedAt())
                .finishedAt(job.getFinishedAt())
                .build();
    }
}
