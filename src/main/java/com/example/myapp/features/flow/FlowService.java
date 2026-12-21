package com.example.myapp.features.flow;

import com.example.myapp.exception.PublicErrorMessages;
import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.flow.dto.FlowDtos.*;
import com.example.myapp.features.generator.*;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.generator.dto.CreateVideoJobRequest;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class FlowService {

    private final FlowStoryboardRepository storyboardRepository;
    private final FlowShotRepository shotRepository;
    private final AiJobRepository aiJobRepository;
    private final AiJobService aiJobService;
    private final FfmpegMediaService ffmpegMediaService;
    private final ObjectMapper objectMapper;

    @Transactional
    public List<FlowStoryboardDto> listStoryboards(User user, Long projectId) {
        List<FlowStoryboard> list = projectId != null
                ? storyboardRepository.findByUserIdAndProjectIdOrderByUpdatedAtDesc(user.getId(), projectId)
                : storyboardRepository.findByUserIdOrderByUpdatedAtDesc(user.getId());
        if (list.isEmpty()) {
            FlowStoryboard created = createStoryboardEntity(user, projectId, "Bàn Flow đầu tiên");
            return List.of(toDtoWithLiveStatus(created, user));
        }
        return list.stream().map(sb -> toDtoWithLiveStatus(sb, user)).toList();
    }

    @Transactional
    public List<FlowStoryboardDto> getQueue(User user, Long projectId, int limit) {
        int safeLimit = Math.max(1, Math.min(50, limit));
        List<FlowStoryboardDto> all = listStoryboards(user, projectId);
        return all.size() > safeLimit ? all.subList(0, safeLimit) : all;
    }

    @Transactional
    public FlowStoryboardDto createStoryboard(User user, CreateFlowRequest req) {
        String title = req != null && req.getTitle() != null && !req.getTitle().isBlank()
                ? req.getTitle().trim()
                : "Bàn Flow mới";
        Long projectId = req != null ? req.getProjectId() : null;
        FlowStoryboard created = createStoryboardEntity(user, projectId, title);
        return toDtoWithLiveStatus(created, user);
    }

    @Transactional
    public FlowStoryboardDto saveStoryboard(User user, Long flowId, SaveFlowRequest req) {
        FlowStoryboard sb = storyboardRepository.findByIdAndUserId(flowId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("FlowStoryboard", "id", flowId));
        if (req.getTitle() != null && !req.getTitle().isBlank()) {
            sb.setTitle(req.getTitle().trim());
        }
        if (req.getProjectId() != null) {
            sb.setProjectId(req.getProjectId());
        }

        Map<Long, FlowShot> existingById = new HashMap<>();
        for (FlowShot s : sb.getShots()) {
            existingById.put(s.getId(), s);
        }

        List<FlowShot> nextShots = new ArrayList<>();
        if (req.getShots() != null) {
            int order = 0;
            for (FlowShotDto dto : req.getShots()) {
                FlowShot shot = dto.getId() != null && existingById.containsKey(dto.getId())
                        ? existingById.get(dto.getId())
                        : FlowShot.builder().storyboard(sb).build();
                shot.setStoryboard(sb);
                shot.setShotOrder(order++);
                shot.setTitle(dto.getTitle() != null && !dto.getTitle().isBlank()
                        ? dto.getTitle().trim()
                        : "Shot " + order);
                shot.setModelId(dto.getModelId());
                shot.setMode(dto.getMode() != null && !dto.getMode().isBlank() ? dto.getMode().trim() : "t2v");
                shot.setDuration(dto.getDuration() != null && !dto.getDuration().isBlank() ? dto.getDuration().trim() : "5s");
                shot.setAspectRatio(dto.getAspectRatio() != null && !dto.getAspectRatio().isBlank() ? dto.getAspectRatio().trim() : "16:9");
                shot.setResolution(dto.getResolution() != null && !dto.getResolution().isBlank() ? dto.getResolution().trim() : "720p");
                shot.setPrompt(dto.getPrompt() != null ? dto.getPrompt() : "");
                shot.setReferenceImagesJson(writeJsonList(dto.getReferenceImages()));
                if (dto.getJobUuid() != null && !dto.getJobUuid().isBlank()) {
                    shot.setJobUuid(dto.getJobUuid());
                }
                if (dto.getOutputUrl() != null && !dto.getOutputUrl().isBlank()) {
                    shot.setOutputUrl(dto.getOutputUrl());
                }
                if (dto.getStatus() != null && !dto.getStatus().isBlank()) {
                    shot.setStatus(dto.getStatus());
                }
                nextShots.add(shot);
            }
        }

        sb.getShots().clear();
        sb.getShots().addAll(nextShots);
        FlowStoryboard saved = storyboardRepository.save(sb);
        return toDtoWithLiveStatus(saved, user);
    }

    @Transactional
    public void deleteStoryboard(User user, Long flowId) {
        FlowStoryboard sb = storyboardRepository.findByIdAndUserId(flowId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("FlowStoryboard", "id", flowId));
        storyboardRepository.delete(sb);
    }

    @Transactional
    public FlowShotDto renderShot(User user, Long flowId, Long shotId) {
        FlowStoryboard sb = storyboardRepository.findByIdAndUserId(flowId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("FlowStoryboard", "id", flowId));
        FlowShot shot = shotRepository.findByIdAndStoryboardId(shotId, sb.getId())
                .orElseThrow(() -> new ResourceNotFoundException("FlowShot", "id", shotId));

        if (shot.getModelId() == null || shot.getModelId().isBlank()) {
            throw new IllegalArgumentException("Shot chưa chọn model tạo video.");
        }
        String cleanPrompt = shot.getPrompt() != null ? shot.getPrompt().trim() : "";
        if (cleanPrompt.isEmpty()) {
            throw new IllegalArgumentException("Shot chưa có prompt mô tả cảnh.");
        }

        List<String> refs = readJsonList(shot.getReferenceImagesJson());
        AiJobResponse job = aiJobService.createVideoJob(user, CreateVideoJobRequest.builder()
                .model(shot.getModelId())
                .mode(shot.getMode() != null ? shot.getMode() : "t2v")
                .duration(shot.getDuration() != null ? shot.getDuration() : "5s")
                .resolution(shot.getResolution() != null ? shot.getResolution() : "720p")
                .aspectRatio(shot.getAspectRatio() != null ? shot.getAspectRatio() : "16:9")
                .prompt(cleanPrompt)
                .projectId(sb.getProjectId())
                .referenceImages(refs)
                .build());

        shot.setJobUuid(job.getJobUuid());
        shot.setStatus(job.getStatus() != null ? job.getStatus() : "PROCESSING");
        shot.setOutputUrl(job.getOutputMediaUrl() != null ? job.getOutputMediaUrl() : job.getOutputUrl());
        shot.setErrorMessage("FAILED".equalsIgnoreCase(job.getStatus())
                ? PublicErrorMessages.GENERATION_FAILED
                : null);
        shotRepository.save(shot);
        return toShotDto(shot);
    }

    @Transactional
    public MergeFlowResponse mergeShots(User user, Long flowId, MergeFlowRequest req) {
        FlowStoryboard sb = storyboardRepository.findByIdAndUserId(flowId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("FlowStoryboard", "id", flowId));

        Map<Long, FlowShot> byId = new LinkedHashMap<>();
        for (FlowShot s : sb.getShots()) {
            syncShotStatusFromJob(s, user);
            byId.put(s.getId(), s);
        }

        List<FlowShot> ordered = new ArrayList<>();
        if (req != null && req.getOrderedShotIds() != null && !req.getOrderedShotIds().isEmpty()) {
            for (Long sid : req.getOrderedShotIds()) {
                FlowShot s = byId.get(sid);
                if (s != null && s.getOutputUrl() != null && !s.getOutputUrl().isBlank()) {
                    ordered.add(s);
                }
            }
        } else {
            for (FlowShot s : sb.getShots()) {
                if ("COMPLETED".equalsIgnoreCase(s.getStatus())
                        && s.getOutputUrl() != null && !s.getOutputUrl().isBlank()) {
                    ordered.add(s);
                }
            }
        }

        if (ordered.isEmpty()) {
            throw new IllegalArgumentException("Chưa có clip hoàn thành nào để ghép MP4.");
        }

        List<String> clipUrls = ordered.stream().map(FlowShot::getOutputUrl).toList();
        double bgmVol = req != null && req.getBgmVolume() != null ? req.getBgmVolume() : 0.2;
        FfmpegMediaService.MixOutcome outcome = ffmpegMediaService.exportConcatenatedVideo(
                clipUrls,
                req != null ? req.getMusicUrl() : null,
                req != null ? req.getTrackId() : null,
                bgmVol,
                "flow_" + sb.getFlowUuid()
        );
        if (!outcome.success() || outcome.outputUrl() == null) {
            throw new IllegalStateException(
                    outcome.errorMessage() != null ? outcome.errorMessage() : "Ghép video Flow thất bại."
            );
        }

        sb.setFinalVideoUrl(outcome.outputUrl());
        storyboardRepository.save(sb);

        AiJobResponse recorded = aiJobService.recordCompletedLocalJob(
                user,
                "VIDEO",
                "flow_merge",
                "ffmpeg-flow-merge",
                "leonix-ffmpeg",
                "Flow Storyboard: " + sb.getTitle() + " (" + clipUrls.size() + " clips)",
                outcome.outputUrl(),
                null,
                BigDecimal.ZERO
        );

        return MergeFlowResponse.builder()
                .flowId(sb.getId())
                .videoUrl(outcome.outputUrl())
                .clipCount(clipUrls.size())
                .jobUuid(recorded != null ? recorded.getJobUuid() : sb.getFlowUuid())
                .build();
    }

    private FlowStoryboard createStoryboardEntity(User user, Long projectId, String title) {
        String uuid = "flow_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        FlowStoryboard sb = FlowStoryboard.builder()
                .flowUuid(uuid)
                .user(user)
                .projectId(projectId)
                .title(title)
                .build();
        return storyboardRepository.save(sb);
    }

    private FlowStoryboardDto toDtoWithLiveStatus(FlowStoryboard sb, User user) {
        boolean anyChanged = false;
        for (FlowShot s : sb.getShots()) {
            if (syncShotStatusFromJob(s, user)) {
                anyChanged = true;
            }
        }
        if (anyChanged) {
            storyboardRepository.save(sb);
        }
        return FlowStoryboardDto.builder()
                .id(sb.getId())
                .flowUuid(sb.getFlowUuid())
                .projectId(sb.getProjectId())
                .title(sb.getTitle())
                .finalVideoUrl(sb.getFinalVideoUrl())
                .shots(sb.getShots().stream().map(this::toShotDto).toList())
                .createdAt(sb.getCreatedAt())
                .updatedAt(sb.getUpdatedAt())
                .build();
    }

    private boolean syncShotStatusFromJob(FlowShot shot, User user) {
        if (shot.getJobUuid() == null || shot.getJobUuid().isBlank()) {
            return false;
        }
        if ("COMPLETED".equalsIgnoreCase(shot.getStatus()) || "FAILED".equalsIgnoreCase(shot.getStatus())) {
            return false;
        }
        Optional<AiJob> jobOpt = aiJobRepository.findByJobUuidAndUserId(shot.getJobUuid(), user.getId());
        if (jobOpt.isEmpty()) {
            return false;
        }
        AiJob job = jobOpt.get();
        String prevStatus = shot.getStatus();
        String prevOut = shot.getOutputUrl();
        shot.setStatus(job.getStatus() != null ? job.getStatus() : prevStatus);
        if (job.getOutputMediaUrl() != null && !job.getOutputMediaUrl().isBlank()) {
            shot.setOutputUrl(job.getOutputMediaUrl());
        }
        if (job.getErrorMessage() != null && !job.getErrorMessage().isBlank()) {
            shot.setErrorMessage(PublicErrorMessages.GENERATION_FAILED);
        }
        return !Objects.equals(prevStatus, shot.getStatus()) || !Objects.equals(prevOut, shot.getOutputUrl());
    }

    private FlowShotDto toShotDto(FlowShot s) {
        return FlowShotDto.builder()
                .id(s.getId())
                .shotOrder(s.getShotOrder() != null ? s.getShotOrder() : 0)
                .title(s.getTitle())
                .modelId(s.getModelId())
                .mode(s.getMode())
                .duration(s.getDuration())
                .aspectRatio(s.getAspectRatio())
                .resolution(s.getResolution())
                .prompt(s.getPrompt())
                .referenceImages(readJsonList(s.getReferenceImagesJson()))
                .jobUuid(s.getJobUuid())
                .outputUrl(s.getOutputUrl())
                .status(s.getStatus())
                .errorMessage(s.getErrorMessage())
                .build();
    }

    private List<String> readJsonList(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String writeJsonList(List<String> list) {
        if (list == null || list.isEmpty()) return "[]";
        try {
            return objectMapper.writeValueAsString(list);
        } catch (Exception ex) {
            return "[]";
        }
    }
}
