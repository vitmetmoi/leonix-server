package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.marketing.dto.WorkspaceDraftDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class WorkspaceDraftService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> ALLOWED_KEYS = Set.of(
            "banner",
            "thread-content",
            "thread-video",
            "faceless-content",
            "faceless-video",
            "phongcach",
            "voice-choice"
    );

    private final MarketingWorkspaceDraftRepository draftRepository;

    @Transactional(readOnly = true)
    public WorkspaceDraftDto getDraft(User user, String workspaceKey) {
        String key = normalizeKey(workspaceKey);
        return draftRepository.findByUserIdAndWorkspaceKey(user.getId(), key)
                .map(entity -> WorkspaceDraftDto.builder()
                        .workspaceKey(key)
                        .projectId(entity.getProjectId())
                        .draft(parseJson(entity.getDraftJson()))
                        .updatedAt(entity.getUpdatedAt())
                        .build())
                .orElseGet(() -> WorkspaceDraftDto.builder()
                        .workspaceKey(key)
                        .draft(Collections.emptyMap())
                        .build());
    }

    @Transactional
    public WorkspaceDraftDto saveDraft(User user, String workspaceKey, Object draftPayload, Long projectId) {
        String key = normalizeKey(workspaceKey);
        String serialized = writeJson(draftPayload);
        MarketingWorkspaceDraft entity = draftRepository.findByUserIdAndWorkspaceKey(user.getId(), key)
                .orElseGet(() -> MarketingWorkspaceDraft.builder()
                        .user(user)
                        .workspaceKey(key)
                        .draftJson("{}")
                        .build());
        entity.setProjectId(projectId);
        entity.setDraftJson(serialized);
        MarketingWorkspaceDraft saved = draftRepository.save(entity);
        return WorkspaceDraftDto.builder()
                .workspaceKey(key)
                .projectId(saved.getProjectId())
                .draft(parseJson(saved.getDraftJson()))
                .updatedAt(saved.getUpdatedAt())
                .build();
    }

    private static String normalizeKey(String raw) {
        String clean = raw == null ? "" : raw.trim().toLowerCase();
        if (!ALLOWED_KEYS.contains(clean)) {
            throw new IllegalArgumentException("Workspace key không hợp lệ: " + raw);
        }
        return clean;
    }

    private static Object parseJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return MAPPER.readValue(raw, Object.class);
        } catch (Exception ex) {
            return Collections.emptyMap();
        }
    }

    private static String writeJson(Object payload) {
        if (payload == null) {
            return "{}";
        }
        if (payload instanceof String s) {
            return s;
        }
        try {
            return MAPPER.writeValueAsString(payload);
        } catch (Exception ex) {
            return "{}";
        }
    }
}
