package com.example.myapp.features.gateway;

import java.util.Locale;
import java.util.Map;

/**
 * Shared provider and model identifier helpers for TTS/Voice dispatch across Gateway, Jobs,
 * Marketing short-video synthesis, and Admin upstream model syncing.
 */
public final class VoiceModelHelper {

    private static final Map<String, String> ELEVENLABS_MODEL_ALIASES = Map.of(
            "multilingual-v2", "eleven_multilingual_v2",
            "flash-v2.5", "eleven_flash_v2_5",
            "flash-v2_5", "eleven_flash_v2_5",
            "turbo-v2.5", "eleven_turbo_v2_5",
            "turbo-v2_5", "eleven_turbo_v2_5",
            "v3", "eleven_v3"
    );

    private VoiceModelHelper() {
    }

    public static boolean isVoiceProvider(String provider) {
        if (provider == null || provider.isBlank()) {
            return false;
        }
        String lower = provider.trim().toLowerCase(Locale.ROOT);
        return lower.contains("eleven") || lower.contains("minimax");
    }

    public static String resolveVoiceProvider(AiModel model, String requestedProvider) {
        String candidate = requestedProvider;
        if ((candidate == null || candidate.isBlank()) && model != null) {
            candidate = model.getProvider();
        }
        if ((candidate == null || candidate.isBlank()) && model != null) {
            candidate = model.getId();
        }
        if (candidate == null || candidate.isBlank()) {
            return "elevenlabs";
        }
        String lower = candidate.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("minimax") || lower.startsWith("speech-")) {
            return "minimax";
        }
        if (lower.contains("eleven")) {
            return "elevenlabs";
        }
        if (lower.contains("free") || lower.contains("leonix")) {
            return "leonix-free";
        }
        return candidate.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Resolve an upstream TTS model ID (e.g. Jenca's {@code modelId} expects
     * {@code eleven_multilingual_v2} or {@code speech-2.8-turbo} rather than a slash-prefixed catalog ID).
     */
    public static String resolveUpstreamVoiceModelId(String catalogModelId, String provider) {
        if (catalogModelId == null || catalogModelId.isBlank()) {
            return "minimax".equalsIgnoreCase(provider) ? "speech-2.8-turbo" : "eleven_multilingual_v2";
        }
        String clean = catalogModelId.trim();
        int slash = clean.indexOf('/');
        if (slash > 0 && slash < clean.length() - 1) {
            clean = clean.substring(slash + 1).trim();
        }
        if ("elevenlabs".equalsIgnoreCase(provider)) {
            String mapped = ELEVENLABS_MODEL_ALIASES.get(clean.toLowerCase(Locale.ROOT));
            if (mapped != null) {
                return mapped;
            }
            if (!clean.startsWith("eleven_")) {
                return "eleven_" + clean.replace('-', '_').replace('.', '_');
            }
        }
        return clean;
    }
}
