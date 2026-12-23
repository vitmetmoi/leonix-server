package com.example.myapp.features.sampleprompt;

import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.sampleprompt.dto.SamplePromptRequest;
import com.example.myapp.features.sampleprompt.dto.SamplePromptResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class SamplePromptServiceImpl implements SamplePromptService {
    private final SamplePromptRepository repository;

    @Override
    @Transactional(readOnly = true)
    public List<SamplePromptResponse> list(String category, String serviceType, String query, boolean includeUnpublished) {
        return repository.search(
                        normalizeFilter(category),
                        normalizeFilter(serviceType),
                        normalizeFilter(query),
                        includeUnpublished)
                .stream()
                .map(this::map)
                .toList();
    }

    @Override
    @Transactional
    public SamplePromptResponse create(SamplePromptRequest request) {
        SamplePrompt prompt = new SamplePrompt();
        apply(prompt, request);
        SamplePrompt saved = repository.save(prompt);
        log.info("Created sample prompt '{}' (id: {})", saved.getTitle(), saved.getId());
        return map(saved);
    }

    @Override
    @Transactional
    public SamplePromptResponse update(Long id, SamplePromptRequest request) {
        SamplePrompt prompt = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("SamplePrompt", "id", id));
        apply(prompt, request);
        prompt.setUpdatedAt(LocalDateTime.now());
        return map(repository.save(prompt));
    }

    @Override
    @Transactional
    public void delete(Long id) {
        if (!repository.existsById(id)) {
            throw new ResourceNotFoundException("SamplePrompt", "id", id);
        }
        repository.deleteById(id);
        log.info("Deleted sample prompt id: {}", id);
    }

    private void apply(SamplePrompt target, SamplePromptRequest request) {
        target.setTitle(request.getTitle().trim());
        target.setCategory(request.getCategory().trim().toLowerCase());
        target.setServiceType(request.getServiceType().trim().toUpperCase());
        target.setPrompt(request.getPrompt());
        target.setModelName(trimOrNull(request.getModelName()));
        target.setAspectRatio(trimOrNull(request.getAspectRatio()));
        target.setMediaUrl(trimOrNull(request.getMediaUrl()));
        target.setMediaType(trimOrDefault(request.getMediaType(), request.getServiceType()).toUpperCase());
        target.setSourceUrl(trimOrNull(request.getSourceUrl()));
        target.setSourcePageUrl(trimOrNull(request.getSourcePageUrl()));
        target.setWorkbenchUrl(trimOrNull(request.getWorkbenchUrl()));
        target.setSourceAuthor(trimOrNull(request.getSourceAuthor()));
        target.setSourceLicense(trimOrNull(request.getSourceLicense()));
        target.setSlug(request.getSlug().trim());
        target.setIsPublished(request.getIsPublished() == null || request.getIsPublished());
        target.setDisplayOrder(request.getDisplayOrder() == null ? 0 : request.getDisplayOrder());
        if (target.getCreatedAt() == null) target.setCreatedAt(LocalDateTime.now());
        if (target.getLikesCount() == null) target.setLikesCount(0);
    }

    private SamplePromptResponse map(SamplePrompt p) {
        return SamplePromptResponse.builder()
                .id(p.getId()).title(p.getTitle()).category(p.getCategory()).serviceType(p.getServiceType())
                .prompt(p.getPrompt()).modelName(p.getModelName()).aspectRatio(p.getAspectRatio())
                .mediaUrl(p.getMediaUrl()).mediaType(p.getMediaType()).sourceUrl(p.getSourceUrl())
                .sourcePageUrl(p.getSourcePageUrl()).workbenchUrl(p.getWorkbenchUrl())
                .sourceAuthor(p.getSourceAuthor()).sourceLicense(p.getSourceLicense()).slug(p.getSlug())
                .isPublished(p.getIsPublished()).displayOrder(p.getDisplayOrder()).likesCount(p.getLikesCount())
                .createdAt(p.getCreatedAt()).updatedAt(p.getUpdatedAt()).build();
    }

    private static String normalizeFilter(String value) {
        return value == null || value.isBlank() ? "" : value.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static String trimOrNull(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    private static String trimOrDefault(String value, String fallback) { return value == null || value.isBlank() ? fallback : value.trim(); }
}
