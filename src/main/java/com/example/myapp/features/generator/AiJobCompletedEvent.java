package com.example.myapp.features.generator;

/**
 * Spring application event published when an AI generation job reaches COMPLETED state
 * and its raw output media has been persisted locally.
 */
public record AiJobCompletedEvent(
        Long jobId,
        String jobUuid,
        String serviceType,
        String outputMediaUrl
) {
}
