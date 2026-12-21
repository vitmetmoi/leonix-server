package com.example.myapp.features.sales;

import com.example.myapp.features.generator.AiJobCompletedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Listens for completed AI video/image jobs after DB commit and automatically mixes
 * background music or syncs generated storyboard stills.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class SalesStoryboardAudioListener {

    private final SalesService salesService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAiJobCompleted(AiJobCompletedEvent event) {
        if (event == null || event.serviceType() == null) {
            return;
        }
        try {
            if ("VIDEO".equalsIgnoreCase(event.serviceType())) {
                salesService.handleCompletedVideoJob(event.jobUuid());
            } else if ("IMAGE".equalsIgnoreCase(event.serviceType())) {
                salesService.handleCompletedImageJob(event.jobUuid());
            }
        } catch (Exception ex) {
            log.warn("Auto post-processing failed for completed job {}: {}", event.jobUuid(), ex.getMessage());
        }
    }
}
