package com.example.myapp.features.library;

import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.generator.AiJob;
import com.example.myapp.features.library.dto.MediaAssetResponse;
import com.example.myapp.features.upload.FileUploadService;
import com.example.myapp.features.upload.dto.UploadResponse;
import com.example.myapp.features.workspace.Project;
import com.example.myapp.features.workspace.ProjectRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class MediaAssetServiceImpl implements MediaAssetService {

    private final MediaAssetRepository mediaAssetRepository;
    private final ProjectRepository projectRepository;
    private final FileUploadService fileUploadService;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(readOnly = true)
    public List<MediaAssetResponse> listAssets(User user, String mediaType, Long projectId, Boolean isFavorite, Pageable pageable) {
        String typeFilter = (mediaType != null && !mediaType.isBlank()) ? mediaType.toUpperCase(Locale.ROOT) : null;
        return mediaAssetRepository.findAssets(user.getId(), typeFilter, projectId, isFavorite, pageable)
                .stream()
                .map(this::mapToAssetResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public MediaAssetResponse uploadAsset(User user, MultipartFile file, Long projectId) {
        UploadResponse uploaded = fileUploadService.uploadMedia(file);
        Project project = null;
        if (projectId != null) {
            project = projectRepository.findByIdAndUserId(projectId, user.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Project", "id", projectId));
        }
        String ct = uploaded.getContentType() != null ? uploaded.getContentType().toLowerCase(Locale.ROOT) : "";
        String mediaType = ct.startsWith("video/") ? "VIDEO" : ct.startsWith("audio/") ? "AUDIO" : "IMAGE";
        String origName = (file.getOriginalFilename() != null && !file.getOriginalFilename().isBlank())
                ? file.getOriginalFilename().trim()
                : (uploaded.getFileName() != null ? uploaded.getFileName() : "upload");
        String escapedName = origName.replace("\"", "\\\"");

        MediaAsset asset = MediaAsset.builder()
                .user(user)
                .project(project)
                .mediaType(mediaType)
                .url(uploaded.getFileUrl())
                .thumbnailUrl("IMAGE".equals(mediaType) ? uploaded.getFileUrl() : null)
                .fileName(origName)
                .fileSize(uploaded.getSize())
                .isFavorite(false)
                .metadata("{\"promptSnippet\":\"" + escapedName + "\",\"source\":\"user-upload\"}")
                .build();
        MediaAsset saved = mediaAssetRepository.save(asset);
        log.info("Uploaded library asset id={} ({}) for user={}", saved.getId(), mediaType, user.getEmail());
        return mapToAssetResponse(saved);
    }

    @Override
    @Transactional
    public MediaAssetResponse toggleFavorite(User user, Long assetId) {
        MediaAsset asset = mediaAssetRepository.findByIdAndUserId(assetId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("MediaAsset", "id", assetId));

        asset.setIsFavorite(!Boolean.TRUE.equals(asset.getIsFavorite()));
        MediaAsset saved = mediaAssetRepository.save(asset);
        log.info("Toggled favorite for asset ID {}: {}", assetId, saved.getIsFavorite());
        return mapToAssetResponse(saved);
    }

    @Override
    @Transactional
    public void deleteAsset(User user, Long assetId) {
        MediaAsset asset = mediaAssetRepository.findByIdAndUserId(assetId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("MediaAsset", "id", assetId));
        mediaAssetRepository.delete(asset);
        log.info("Deleted asset ID {} by user {}", assetId, user.getEmail());
    }

    @Override
    @Transactional
    public void batchDeleteAssets(User user, List<Long> assetIds) {
        if (assetIds == null || assetIds.isEmpty()) return;
        List<MediaAsset> assets = mediaAssetRepository.findByIdInAndUserId(assetIds, user.getId());
        mediaAssetRepository.deleteAll(assets);
        log.info("Batch deleted {} assets by user {}", assets.size(), user.getEmail());
    }

    @Override
    @Transactional
    public void batchAssignProject(User user, List<Long> assetIds, Long projectId) {
        if (assetIds == null || assetIds.isEmpty()) return;
        Project project = null;
        if (projectId != null) {
            project = projectRepository.findByIdAndUserId(projectId, user.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Project", "id", projectId));
        }
        List<MediaAsset> assets = mediaAssetRepository.findByIdInAndUserId(assetIds, user.getId());
        for (MediaAsset asset : assets) {
            asset.setProject(project);
        }
        mediaAssetRepository.saveAll(assets);
        log.info("Assigned {} assets to project {} for user {}", assets.size(), projectId, user.getEmail());
    }

    private MediaAssetResponse mapToAssetResponse(MediaAsset asset) {
        AiJob job = asset.getJob();
        String modelId = null;
        String modelName = null;
        String inputMode = "upload";
        String status = "COMPLETED";
        BigDecimal costCredits = BigDecimal.ZERO;
        String promptSnippet = extractPromptFromMetadata(asset.getMetadata());

        if (job != null) {
            inputMode = job.getInputMode() != null ? job.getInputMode() : job.getServiceType();
            status = job.getStatus() != null ? job.getStatus() : "COMPLETED";
            costCredits = job.getCostCredits() != null ? job.getCostCredits() : BigDecimal.ZERO;
            if (job.getModel() != null) {
                modelId = job.getModel().getId();
                modelName = job.getModel().getName() != null ? job.getModel().getName() : modelId;
            }
            if (job.getPrompt() != null && !job.getPrompt().isBlank()) {
                promptSnippet = job.getPrompt();
            }
        }
        if ((promptSnippet == null || promptSnippet.isBlank()) && asset.getFileName() != null) {
            promptSnippet = asset.getFileName();
        }
        if (modelName == null) {
            modelName = "Tải lên thủ công";
        }

        return MediaAssetResponse.builder()
                .id(asset.getId())
                .mediaType(asset.getMediaType())
                .url(asset.getUrl())
                .thumbnailUrl(asset.getThumbnailUrl())
                .fileName(asset.getFileName())
                .fileSize(asset.getFileSize())
                .durationSeconds(asset.getDurationSeconds())
                .width(asset.getWidth())
                .height(asset.getHeight())
                .isFavorite(asset.getIsFavorite())
                .metadata(asset.getMetadata())
                .projectId(asset.getProject() != null ? asset.getProject().getId() : null)
                .projectName(asset.getProject() != null ? asset.getProject().getName() : null)
                .jobUuid(job != null ? job.getJobUuid() : null)
                .modelId(modelId)
                .model(modelName)
                .inputMode(inputMode)
                .status(status)
                .costCredits(costCredits)
                .promptSnippet(promptSnippet)
                .createdAt(asset.getCreatedAt())
                .build();
    }

    private String extractPromptFromMetadata(String rawMetadata) {
        if (rawMetadata == null || rawMetadata.isBlank()) return null;
        try {
            JsonNode node = objectMapper.readTree(rawMetadata);
            if (node != null && node.hasNonNull("promptSnippet")) {
                return node.get("promptSnippet").asText();
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
