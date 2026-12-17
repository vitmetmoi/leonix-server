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
        return saveNewScene(userId, templateId, templateName, title, contentText, null,
                durationSeconds, musicEnabled, sfxEnabled, musicTrackId, htmlCode, null);
    }

    @Transactional
    public StyleScene saveNewScene(
            Long userId,
            String templateId,
            String templateName,
            String title,
            String contentText,
            String scriptTopic,
            int durationSeconds,
            boolean musicEnabled,
            boolean sfxEnabled,
            String musicTrackId,
            String htmlCode,
            String scriptSegmentsJson
    ) {
        return saveNewScene(userId, templateId, templateName, title, contentText, scriptTopic,
                durationSeconds, musicEnabled, sfxEnabled, musicTrackId, htmlCode, scriptSegmentsJson,
                false, null, null);
    }

    @Transactional
    public StyleScene saveNewScene(
            Long userId,
            String templateId,
            String templateName,
            String title,
            String contentText,
            String scriptTopic,
            int durationSeconds,
            boolean musicEnabled,
            boolean sfxEnabled,
            String musicTrackId,
            String htmlCode,
            String scriptSegmentsJson,
            boolean voiceEnabled,
            String voiceConfigJson,
            String voiceAudioUrl
    ) {
        return saveNewScene(userId, templateId, templateName, title, contentText, scriptTopic,
                durationSeconds, musicEnabled, sfxEnabled, musicTrackId, htmlCode, scriptSegmentsJson,
                voiceEnabled, voiceConfigJson, voiceAudioUrl, true, null);
    }

    @Transactional
    public StyleScene saveNewScene(
            Long userId,
            String templateId,
            String templateName,
            String title,
            String contentText,
            String scriptTopic,
            int durationSeconds,
            boolean musicEnabled,
            boolean sfxEnabled,
            String musicTrackId,
            String htmlCode,
            String scriptSegmentsJson,
            boolean voiceEnabled,
            String voiceConfigJson,
            String voiceAudioUrl,
            boolean subtitleEnabled,
            String subtitleConfigJson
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
                .scriptTopic(scriptTopic)
                .durationSeconds(durationSeconds)
                .musicEnabled(musicEnabled)
                .sfxEnabled(sfxEnabled)
                .musicTrackId(musicTrackId)
                .voiceEnabled(voiceEnabled)
                .voiceConfigJson(voiceConfigJson)
                .voiceAudioUrl(voiceAudioUrl)
                .subtitleEnabled(subtitleEnabled)
                .subtitleConfigJson(subtitleConfigJson)
                .htmlCode(htmlCode)
                .scriptSegmentsJson(scriptSegmentsJson)
                .editCount(0)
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

    @Transactional
    public StyleScene updateEditedSegments(
            Long userId,
            String sceneUuid,
            String updatedSegmentsJson,
            String fallbackHtmlCode
    ) {
        StyleScene existing = styleSceneRepository.findBySceneUuidAndUserId(sceneUuid, userId)
                .orElseThrow(() -> new ResourceNotFoundException("StyleScene", "sceneUuid", sceneUuid));
        existing.setScriptSegmentsJson(updatedSegmentsJson);
        if (fallbackHtmlCode != null && !fallbackHtmlCode.isBlank()) {
            existing.setHtmlCode(fallbackHtmlCode);
        }
        int curEdits = existing.getEditCount() != null ? existing.getEditCount() : 0;
        existing.setEditCount(curEdits + 1);
        return styleSceneRepository.save(existing);
    }

    @Transactional
    public StyleScene updateSceneSubtitle(
            Long userId,
            String sceneUuid,
            boolean subtitleEnabled,
            String subtitleConfigJson
    ) {
        StyleScene existing = styleSceneRepository.findBySceneUuidAndUserId(sceneUuid, userId)
                .orElseThrow(() -> new ResourceNotFoundException("StyleScene", "sceneUuid", sceneUuid));
        existing.setSubtitleEnabled(subtitleEnabled);
        if (subtitleConfigJson != null) {
            existing.setSubtitleConfigJson(subtitleConfigJson);
        }
        return styleSceneRepository.save(existing);
    }
}
