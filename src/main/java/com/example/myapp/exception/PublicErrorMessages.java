package com.example.myapp.exception;

import java.util.Locale;

/** User-facing messages that never include upstream/provider diagnostics. */
public final class PublicErrorMessages {
    private PublicErrorMessages() {
    }

    public static final String GENERATION_FAILED =
            "Generation failed. Please try again later. Any applicable credits have been refunded.";
    public static final String SCRIPT_GENERATION_FAILED =
            "Could not generate the script. Please try again later. Any applicable credits have been refunded.";
    public static final String UNEXPECTED_ERROR = "An unexpected error occurred. Please try again later.";

    public static String safeExceptionMessage(String message, String fallback) {
        if (message == null || message.isBlank()) return fallback;
        String lower = message.toLowerCase(Locale.ROOT);
        if (lower.contains("upstream")
                || lower.contains("provider")
                || lower.contains("model")
                || lower.contains("http://")
                || lower.contains("https://")
                || lower.contains("restclient")
                || lower.contains("rate limit")
                || lower.contains("api key")
                || lower.contains("authorization")
                || lower.contains("connection refused")
                || lower.contains("timeout")) {
            return fallback;
        }
        return message;
    }
}
