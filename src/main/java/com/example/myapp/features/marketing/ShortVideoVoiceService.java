package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.gateway.AiCapabilityRepository;
import com.example.myapp.features.gateway.AiModel;
import com.example.myapp.features.gateway.AiModelPricing;
import com.example.myapp.features.gateway.AiModelPricingRepository;
import com.example.myapp.features.gateway.AiModelRepository;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.generator.dto.CreateVoiceJobRequest;
import com.example.myapp.features.marketing.dto.*;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class ShortVideoVoiceService {

    private final AiModelRepository aiModelRepository;
    private final AiCapabilityRepository aiCapabilityRepository;
    private final AiModelPricingRepository aiModelPricingRepository;
    private final AiJobService aiJobService;
    private final FfmpegMediaService ffmpegMediaService;
    private final WalletService walletService;

    private static final List<VoiceCatalogDto.LanguageDto> CORE_LANGUAGES = List.of(
            new VoiceCatalogDto.LanguageDto("vi", "Tiếng Việt"),
            new VoiceCatalogDto.LanguageDto("en", "English"),
            new VoiceCatalogDto.LanguageDto("zh", "中文"),
            new VoiceCatalogDto.LanguageDto("ja", "日本語"),
            new VoiceCatalogDto.LanguageDto("ko", "한국어"),
            new VoiceCatalogDto.LanguageDto("th", "ภาษาไทย"),
            new VoiceCatalogDto.LanguageDto("fr", "Français"),
            new VoiceCatalogDto.LanguageDto("de", "Deutsch"),
            new VoiceCatalogDto.LanguageDto("es", "Español"),
            new VoiceCatalogDto.LanguageDto("id", "Bahasa Indonesia")
    );

    private static final List<VoiceCatalogDto.VoicePresetDto> FREE_VOICES = List.of(
            new VoiceCatalogDto.VoicePresetDto("ngoc_lam", "Ngọc Lam", "vi", "Female", "Young", "Conversational", "Nữ miền Bắc · Truyền cảm"),
            new VoiceCatalogDto.VoicePresetDto("nam_khanh", "Nam Khánh", "vi", "Male", "Middle-aged", "Narration", "Nam miền Nam · Trầm ấm"),
            new VoiceCatalogDto.VoicePresetDto("thu_trang", "Thu Trang", "vi", "Female", "Young", "Social media", "Nữ miền Nam · Năng động"),
            new VoiceCatalogDto.VoicePresetDto("tuan_dung", "Tuấn Dũng", "vi", "Male", "Middle-aged", "News", "Nam miền Bắc · Tin tức"),
            new VoiceCatalogDto.VoicePresetDto("mai_huong", "Mai Hương", "vi", "Female", "Middle-aged", "Storytelling", "Nữ miền Trung · Kể chuyện"),
            new VoiceCatalogDto.VoicePresetDto("en_us_001", "Jessie", "en", "Female", "Young", "Social media", "English US · Clear"),
            new VoiceCatalogDto.VoicePresetDto("en_us_006", "Joey", "en", "Male", "Young", "Narration", "English US · Warm")
    );

    public VoiceCatalogDto getCatalog() {
        List<AiModel> voiceModels = aiModelRepository.findByServiceTypeAndIsActiveTrueOrderByDisplayOrderAsc("VOICE");

        List<VoiceCatalogDto.ProviderDto> providers = new ArrayList<>();
        providers.add(VoiceCatalogDto.ProviderDto.builder()
                .id("leonix-free")
                .name("LeoNix Free")
                .subtitle("Miễn phí · Cơ bản")
                .free(true)
                .toneHex("#22d3ee")
                .speedMin(0.5)
                .speedMax(2.0)
                .supportsPitch(true)
                .emotions(List.of())
                .models(List.of(VoiceCatalogDto.ModelDto.builder()
                        .id("Leonix Free")
                        .name("LeoNix Free")
                        .description("Giọng đọc miễn phí tích hợp, dùng ngay không tốn credit.")
                        .creditsPerChar(0.0)
                        .supportsEmotions(false)
                        .supportsSrt(false)
                        .build()))
                .voices(FREE_VOICES)
                .languages(CORE_LANGUAGES)
                .build());

        List<VoiceCatalogDto.ModelDto> elevenModels = new ArrayList<>();
        List<VoiceCatalogDto.ModelDto> minimaxModels = new ArrayList<>();
        for (AiModel m : voiceModels) {
            String prov = m.getProvider() != null ? m.getProvider().toLowerCase(Locale.ROOT) : "";
            double perChar = resolvePerCharCredits(m.getId(), prov);
            VoiceCatalogDto.ModelDto dto = VoiceCatalogDto.ModelDto.builder()
                    .id(m.getId())
                    .name(m.getName())
                    .description("Mô hình AI Gateway (" + m.getProvider() + ")")
                    .creditsPerChar(perChar)
                    .supportsEmotions(m.getId().contains("v3") || prov.contains("minimax"))
                    .supportsSrt(true)
                    .build();
            if (prov.contains("minimax")) {
                minimaxModels.add(dto);
            } else if (prov.contains("eleven")) {
                elevenModels.add(dto);
            }
        }

        if (minimaxModels.isEmpty()) {
            minimaxModels.add(VoiceCatalogDto.ModelDto.builder()
                    .id("speech-2.8-turbo")
                    .name("MiniMax Speech 2.8 Turbo")
                    .description("Ưu tiên tốc độ cho nội dung đa ngôn ngữ.")
                    .creditsPerChar(0.6)
                    .supportsEmotions(true)
                    .supportsSrt(true)
                    .build());
        }
        if (elevenModels.isEmpty()) {
            elevenModels.add(VoiceCatalogDto.ModelDto.builder()
                    .id("elevenlabs/multilingual-v2")
                    .name("ElevenLabs Multilingual v2")
                    .description("Giọng kể tự nhiên cho video dài & review.")
                    .creditsPerChar(1.0)
                    .supportsEmotions(true)
                    .supportsSrt(true)
                    .build());
        }

        providers.add(VoiceCatalogDto.ProviderDto.builder()
                .id("minimax")
                .name("MiniMax")
                .subtitle("Nhanh · Đa ngôn ngữ")
                .free(false)
                .toneHex("#e2167e")
                .speedMin(0.5)
                .speedMax(2.0)
                .supportsPitch(true)
                .emotions(List.of("None", "Happy", "Sad", "Angry", "Fearful", "Surprised", "Calm"))
                .models(minimaxModels)
                .voices(FREE_VOICES)
                .languages(CORE_LANGUAGES)
                .build());

        providers.add(VoiceCatalogDto.ProviderDto.builder()
                .id("elevenlabs")
                .name("ElevenLabs")
                .subtitle("Biểu cảm tốt nhất")
                .free(false)
                .toneHex("#f97316")
                .speedMin(0.7)
                .speedMax(1.2)
                .supportsPitch(false)
                .emotions(List.of("None", "Happy", "Sad", "Angry", "Excited", "Calm", "Whisper"))
                .models(elevenModels)
                .voices(FREE_VOICES)
                .languages(CORE_LANGUAGES)
                .build());

        return VoiceCatalogDto.builder()
                .ready(true)
                .providers(providers)
                .build();
    }

    public VoiceQuoteResponse calculateQuote(VoiceQuoteRequest req) {
        String provider = req.getProvider() != null ? req.getProvider().toLowerCase(Locale.ROOT) : "leonix-free";
        String modelId = req.getModelId() != null ? req.getModelId() : "Leonix Free";
        boolean isFree = provider.contains("free") || "Leonix Free".equalsIgnoreCase(modelId);
        double rate = isFree ? 0.0 : resolvePerCharCredits(modelId, provider);
        boolean exportSrt = !isFree && Boolean.TRUE.equals(req.getExportSrt());

        List<String> segs = req.getSegments() != null ? req.getSegments() : List.of();
        List<BigDecimal> segCosts = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        int totalChars = 0;

        for (String seg : segs) {
            String clean = seg == null ? "" : seg.trim();
            int chars = clean.codePointCount(0, clean.length());
            totalChars += chars;
            if (isFree || chars == 0) {
                segCosts.add(BigDecimal.ZERO);
                continue;
            }
            double units = Math.ceil(chars * rate);
            if (exportSrt) {
                units = Math.ceil(units * 1.15);
            }
            BigDecimal segCost = BigDecimal.valueOf(Math.max(1L, Math.round(units)))
                    .setScale(2, RoundingMode.HALF_UP);
            segCosts.add(segCost);
            total = total.add(segCost);
        }

        return VoiceQuoteResponse.builder()
                .provider(provider)
                .modelId(modelId)
                .totalCharacters(totalChars)
                .totalCredits(total)
                .includesCaptionsSurcharge(exportSrt)
                .segmentCredits(segCosts)
                .build();
    }

    public VoiceSynthesizeResponse synthesize(User user, VoiceSynthesizeRequest req) {
        String provider = req.getProvider() != null ? req.getProvider().toLowerCase(Locale.ROOT) : "leonix-free";
        String modelId = req.getModelId() != null && !req.getModelId().isBlank() ? req.getModelId().trim() : "Leonix Free";
        String cleanText = req.getText().trim();
        double estSeconds = estimateSpeechDurationSeconds(cleanText, req.getSpeed());

        boolean hasActiveGatewayUpstream = aiModelRepository.findById(modelId)
                .map(m -> aiCapabilityRepository.findByModelIdAndIsActiveTrue(m.getId()).stream()
                        .anyMatch(c -> "tts".equalsIgnoreCase(c.getCapabilityCode()) && c.getDispatchGroup() != null))
                .orElse(false);

        boolean isFreeProvider = provider.contains("free") || "Leonix Free".equalsIgnoreCase(modelId);
        if (hasActiveGatewayUpstream) {
            AiJobResponse job = aiJobService.createVoiceJob(user, CreateVoiceJobRequest.builder()
                    .model(modelId)
                    .text(cleanText)
                    .voiceId(req.getVoiceId())
                    .language(req.getLanguageCode())
                    .speed(req.getSpeed())
                    .pitch(req.getPitch())
                    .exportSrt(req.getExportSrt())
                    .projectId(req.getProjectId())
                    .build());

            if ("FAILED".equalsIgnoreCase(job.getStatus())) {
                if (!isFreeProvider) {
                    throw new IllegalStateException(
                            job.getErrorMessage() != null ? job.getErrorMessage() : "Tạo giọng nói thất bại.");
                }
            } else {
                Wallet w = walletService.getOrCreateWallet(user);
                return VoiceSynthesizeResponse.builder()
                        .jobUuid(job.getJobUuid())
                        .audioUrl(job.getOutputUrl())
                        .durationSeconds(estSeconds)
                        .costCredits(job.getCostCredits() != null ? job.getCostCredits() : BigDecimal.ZERO)
                        .availableBalance(w.getAvailable())
                        .timedFallback(false)
                        .build();
            }
        } else if (!isFreeProvider) {
            throw new IllegalArgumentException(
                    "Model giọng nói '" + modelId + "' chưa có Upstream Node hoạt động trong Admin > AI Gateway. Vui lòng chọn LeoNix Free hoặc cấu hình node TTS.");
        }

        String wavUrl = ffmpegMediaService.writeSilentWav(estSeconds, "seg");
        Wallet w = walletService.getOrCreateWallet(user);
        return VoiceSynthesizeResponse.builder()
                .jobUuid("free_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12))
                .audioUrl(wavUrl)
                .durationSeconds(estSeconds)
                .costCredits(BigDecimal.ZERO)
                .availableBalance(w.getAvailable())
                .timedFallback(true)
                .note("Chế độ timing miễn phí (chưa gắn TTS upstream): chạy phụ đề khớp nhịp đọc + nhạc nền.")
                .build();
    }

    private double resolvePerCharCredits(String modelId, String providerLower) {
        List<AiModelPricing> tiers = aiModelPricingRepository.findByModelId(modelId);
        if (tiers != null && !tiers.isEmpty()) {
            AiModelPricing p = tiers.get(0);
            if ("PER_1K_CHARS".equalsIgnoreCase(p.getPriceUnit()) && p.getSellPrice() != null) {
                return p.getSellPrice().doubleValue() / 1000.0;
            }
        }
        String lower = modelId.toLowerCase(Locale.ROOT);
        if (lower.contains("flash") || lower.contains("turbo") && providerLower.contains("eleven")) {
            return 0.5;
        }
        if (lower.contains("turbo") && providerLower.contains("minimax")) {
            return 0.6;
        }
        return 1.0;
    }

    private static double estimateSpeechDurationSeconds(String text, Double speed) {
        String[] words = text.split("\\s+");
        int wordCount = Math.max(1, words.length);
        double sp = (speed != null && speed > 0.25 && speed < 3.0) ? speed : 1.0;
        return Math.max(2.0, Math.min(300.0, (wordCount / 2.6) / sp));
    }
}
