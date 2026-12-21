package com.example.myapp.features.gateway;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Shared provider and model identifier helpers for TTS/Voice dispatch across Gateway, Jobs,
 * Marketing short-video synthesis, and Admin upstream model syncing.
 */
public final class VoiceModelHelper {

    private static final Map<String, String> ELEVENLABS_MODEL_ALIASES = Map.ofEntries(
            Map.entry("multilingual-v2", "eleven_multilingual_v2"),
            Map.entry("eleven-multilingual-v2", "eleven_multilingual_v2"),
            Map.entry("flash-v2.5", "eleven_flash_v2_5"),
            Map.entry("flash-v2_5", "eleven_flash_v2_5"),
            Map.entry("eleven-flash-v2.5", "eleven_flash_v2_5"),
            Map.entry("eleven_flash_v2_5", "eleven_flash_v2_5"),
            Map.entry("turbo-v2.5", "eleven_turbo_v2_5"),
            Map.entry("turbo-v2_5", "eleven_turbo_v2_5"),
            Map.entry("eleven-turbo-v2.5", "eleven_turbo_v2_5"),
            Map.entry("eleven_turbo_v2_5", "eleven_turbo_v2_5"),
            Map.entry("v3", "eleven_v3"),
            Map.entry("eleven-v3", "eleven_v3"),
            Map.entry("eleven_v3", "eleven_v3")
    );

    /** ElevenLabs Multilingual v2 supports 29 languages (excludes Vietnamese 'vi', Thai 'th', etc.). */
    private static final Set<String> MULTILINGUAL_V2_SUPPORTED_LANGUAGES = Set.of(
            "en", "ja", "zh", "de", "hi", "fr", "ko", "pt", "it", "es",
            "id", "nl", "tr", "fil", "pl", "sv", "bg", "ro", "ar", "cs",
            "el", "fi", "hr", "ms", "sk", "da", "ta", "uk", "ru"
    );

    private static final List<String> MULTILINGUAL_V2_SUPPORTED_SORTED = MULTILINGUAL_V2_SUPPORTED_LANGUAGES.stream()
            .sorted()
            .toList();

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
     * {@code eleven_multilingual_v2}, {@code eleven_v3}, {@code eleven_flash_v2_5} or {@code speech-2.8-turbo}).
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
            String normalized = clean.replace('-', '_').replace('.', '_');
            if (!normalized.toLowerCase(Locale.ROOT).startsWith("eleven_")) {
                return "eleven_" + normalized;
            }
            return normalized;
        }
        return clean;
    }

    public static boolean isLanguageSupported(String catalogOrUpstreamModelId, String provider, String languageCode) {
        if (languageCode == null || languageCode.isBlank()) {
            return true;
        }
        String normProv = resolveVoiceProvider(null, provider);
        if (!"elevenlabs".equals(normProv)) {
            return true;
        }
        String upstream = resolveUpstreamVoiceModelId(catalogOrUpstreamModelId, normProv);
        if ("eleven_multilingual_v2".equalsIgnoreCase(upstream)) {
            String baseLang = languageCode.trim().toLowerCase(Locale.ROOT);
            int sep = Math.max(baseLang.indexOf('-'), baseLang.indexOf('_'));
            if (sep > 0) {
                baseLang = baseLang.substring(0, sep);
            }
            return MULTILINGUAL_V2_SUPPORTED_LANGUAGES.contains(baseLang);
        }
        return true;
    }

    public static List<String> supportedLanguagesForModel(String catalogOrUpstreamModelId, String provider) {
        String normProv = resolveVoiceProvider(null, provider);
        if ("elevenlabs".equals(normProv)
                && "eleven_multilingual_v2".equalsIgnoreCase(resolveUpstreamVoiceModelId(catalogOrUpstreamModelId, normProv))) {
            return MULTILINGUAL_V2_SUPPORTED_SORTED;
        }
        return List.of();
    }

    public static List<String> unsupportedLanguagesForModel(String catalogOrUpstreamModelId, String provider) {
        String normProv = resolveVoiceProvider(null, provider);
        if ("elevenlabs".equals(normProv)
                && "eleven_multilingual_v2".equalsIgnoreCase(resolveUpstreamVoiceModelId(catalogOrUpstreamModelId, normProv))) {
            return List.of("vi", "th", "hu", "no");
        }
        return List.of();
    }

    public static String unsupportedLanguageError(String modelLabel, String provider, String languageCode) {
        if ("elevenlabs".equalsIgnoreCase(resolveVoiceProvider(null, provider))) {
            return "Mô hình " + modelLabel + " không hỗ trợ mã ngôn ngữ '" + languageCode
                    + "'. Với Tiếng Việt (vi), vui lòng chọn ElevenLabs Eleven v3 hoặc ElevenLabs Flash v2.5.";
        }
        return "Mô hình " + modelLabel + " không hỗ trợ mã ngôn ngữ '" + languageCode + "'.";
    }
}
