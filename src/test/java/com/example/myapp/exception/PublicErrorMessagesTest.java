package com.example.myapp.exception;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PublicErrorMessagesTest {
    @Test
    void replacesUpstreamDiagnosticsWithSafeGenerationMessage() {
        assertEquals(
                PublicErrorMessages.GENERATION_FAILED,
                PublicErrorMessages.safeExceptionMessage(
                        "All upstreams failed: openai-model -> 429 https://api.example.test/v1: rate limit exceeded",
                        PublicErrorMessages.GENERATION_FAILED
                )
        );
    }

    @Test
    void preservesLocalUserInputMessage() {
        assertEquals(
                "Prompt is required",
                PublicErrorMessages.safeExceptionMessage("Prompt is required", PublicErrorMessages.GENERATION_FAILED)
        );
    }
}
