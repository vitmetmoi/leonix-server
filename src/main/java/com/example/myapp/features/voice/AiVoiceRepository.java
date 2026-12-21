package com.example.myapp.features.voice;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface AiVoiceRepository extends JpaRepository<AiVoice, Long> {
    List<AiVoice> findByAiProviderIdAndIsActiveTrueOrderBySortOrderAscIdAsc(String providerId);
    List<AiVoice> findByAiProviderIdOrderBySortOrderAscIdAsc(String providerId);
    Optional<AiVoice> findByAiProviderIdAndVoiceId(String providerId, String voiceId);
    List<AiVoice> findAllByAiProviderIdAndVoiceIdIn(String providerId, Collection<String> voiceIds);
    long countByAiProviderId(String providerId);
    List<AiVoice> findAllByAiProviderId(String providerId);
    long countByAiProviderIdAndIsActiveTrue(String providerId);
    long countByIsActiveTrue();
    void deleteAllByAiProviderIdAndIdIn(String providerId, Collection<Long> ids);
}
