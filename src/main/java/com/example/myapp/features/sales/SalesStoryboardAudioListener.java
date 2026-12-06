package com.example.myapp.features.sales;

import com.example.myapp.features.generator.AiJobCompletedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Listens for completed AI video jobs after DB commit and automatically mixes
 * the storyboard's selected Free To Use background music into the video via FFmpeg.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class SalesStoryboardAudioListener {

    private final SalesService salesService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAiJobCompleted(AiJobCompletedEvent event) {
        if (event == null || !"VIDEO".equalsIgnoreCase(event.serviceType())) {
            return;
        }
        try {
            salesService.handleCompletedVideoJob(event.jobUuid());
        } catch (Exception ex) {
            log.warn("Auto BGM mixing failed for completed job {}: {}", event.jobUuid(), ex.getMessage());
        }
    }
}
