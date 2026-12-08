package com.example.myapp.features.marketing;

import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.auth.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Component
@RequiredArgsConstructor
class StyleScenePersistenceHelper {

    private final StyleSceneRepository styleSceneRepository;
    private final UserRepository userRepository;

    @Transactional
    public StyleScene saveNewScene(
            Long userId,
            String templateId,
            String templateName,
            String title,
            String contentText,
            int durationSeconds,
            boolean musicEnabled,
            boolean sfxEnabled,
            String musicTrackId,
            String htmlCode
    ) {
        User owner = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));
        StyleScene entity = StyleScene.builder()
                .sceneUuid("scn_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14))
                .user(owner)
                .templateId(templateId)
                .templateName(templateName)
                .title(title)
                .contentText(contentText)
                .durationSeconds(durationSeconds)
                .musicEnabled(musicEnabled)
                .sfxEnabled(sfxEnabled)
                .musicTrackId(musicTrackId)
                .htmlCode(htmlCode)
                .repairsLeft(2)
                .status("READY")
                .build();
        return styleSceneRepository.save(entity);
    }

    @Transactional
    public StyleScene updateRepairedScene(Long userId, String sceneUuid, String htmlCode) {
        StyleScene existing = styleSceneRepository.findBySceneUuidAndUserId(sceneUuid, userId)
                .orElseThrow(() -> new ResourceNotFoundException("StyleScene", "sceneUuid", sceneUuid));
        existing.setHtmlCode(htmlCode);
        int left = existing.getRepairsLeft() != null ? existing.getRepairsLeft() : 0;
        existing.setRepairsLeft(Math.max(0, left - 1));
        return styleSceneRepository.save(existing);
    }
}
