package com.example.myapp.features.voice;

import com.example.myapp.exception.PublicErrorMessages;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.gateway.*;
import com.example.myapp.features.generator.AiJobPollingScheduler;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.generator.dto.CreateVoiceJobRequest;
import com.example.myapp.features.marketing.MarketingConfigService;
import com.example.myapp.features.marketing.MarketingFeatureConfig;
import com.example.myapp.features.marketing.MarketingLlmHelper;
import com.example.myapp.features.script.ScriptLlmClient;
import com.example.myapp.features.voice.dto.*;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@Slf4j
public class VoiceService {

    private static final long CACHE_TTL_MS = 5 * 60 * 1000L;
    private static final Pattern SRT_TIMESTAMP_PATTERN = Pattern.compile("(\\d{2}):(\\d{2}):(\\d{2}),(\\d{3})");
    private static final Pattern SRT_RANGE_PATTERN = Pattern.compile("\\d{1,2}:\\d{2}:\\d{2}[,\\.]\\d{3}\\s*-->\\s*\\d{1,2}:\\d{2}:\\d{2}[,\\.]\\d{3}");
    private static final Pattern IMAGE_URL_PATTERN = Pattern.compile(".*\\.(png|jpe?g|webp|gif|svg|avif)(\\?.*)?$", Pattern.CASE_INSENSITIVE);

    private final AiModelRepository aiModelRepository;
    private final AiProviderRepository aiProviderRepository;
    private final AiVoiceRepository aiVoiceRepository;
    private final AiCapabilityRepository aiCapabilityRepository;
    private final AiModelPricingRepository aiModelPricingRepository;
    private final AiUpstreamEndpointRepository aiUpstreamEndpointRepository;
    private final AiJobService aiJobService;
    private final AiJobPollingScheduler aiJobPollingScheduler;
    private final FfmpegMediaService ffmpegMediaService;
    private final WalletService walletService;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final MarketingConfigService marketingConfigService;
    private final MarketingLlmHelper marketingLlmHelper;

    private record CacheEntry<T>(T value, long expiresAtMs) {}

    private final Map<String, CacheEntry<List<VoiceCatalogDto.LanguageDto>>> upstreamLanguagesCache = new ConcurrentHashMap<>();
    private final Map<String, CacheEntry<VoiceCatalogDto.VoiceListResponse>> upstreamVoicesCache = new ConcurrentHashMap<>();

    public static final List<VoiceCatalogDto.LanguageDto> CORE_LANGUAGES = List.of(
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

    @Autowired
    public VoiceService(
            AiModelRepository aiModelRepository,
            AiProviderRepository aiProviderRepository,
            AiVoiceRepository aiVoiceRepository,
            AiCapabilityRepository aiCapabilityRepository,
            AiModelPricingRepository aiModelPricingRepository,
            AiUpstreamEndpointRepository aiUpstreamEndpointRepository,
            AiJobService aiJobService,
            AiJobPollingScheduler aiJobPollingScheduler,
            FfmpegMediaService ffmpegMediaService,
            WalletService walletService,
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            MarketingConfigService marketingConfigService,
            MarketingLlmHelper marketingLlmHelper
    ) {
        this.aiModelRepository = aiModelRepository;
        this.aiProviderRepository = aiProviderRepository;
        this.aiVoiceRepository = aiVoiceRepository;
        this.aiCapabilityRepository = aiCapabilityRepository;
        this.aiModelPricingRepository = aiModelPricingRepository;
        this.aiUpstreamEndpointRepository = aiUpstreamEndpointRepository;
        this.aiJobService = aiJobService;
        this.aiJobPollingScheduler = aiJobPollingScheduler;
        this.ffmpegMediaService = ffmpegMediaService;
        this.walletService = walletService;
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
        this.marketingConfigService = marketingConfigService;
        this.marketingLlmHelper = marketingLlmHelper;
    }

    public VoiceCatalogDto getCatalog() {
        List<AiProvider> allActiveProviders = aiProviderRepository.findByIsActiveTrueOrderByDisplayOrderAscNameAsc();
        List<AiModel> activeVoiceModels = aiModelRepository.findByServiceTypeAndIsActiveTrueOrderByDisplayOrderAsc("VOICE");

        Map<String, List<AiModel>> modelsByProvider = new LinkedHashMap<>();
        for (AiModel m : activeVoiceModels) {
            String pid = normalizeProviderId(m.getProvider());
            if (!pid.isEmpty()) {
                modelsByProvider.computeIfAbsent(pid, k -> new ArrayList<>()).add(m);
            }
        }

        List<VoiceCatalogDto.ProviderDto> providerDtos = new ArrayList<>();
        for (AiProvider p : allActiveProviders) {
            List<AiModel> providerModels = modelsByProvider.getOrDefault(p.getId(), List.of());
            boolean supportsVoice = p.supportsServiceType("VOICE") || !providerModels.isEmpty();
            if (!supportsVoice) {
                continue;
            }
            // Only surface real active models from our DB (`ai_models`), never fabricated fallbacks
            List<VoiceCatalogDto.ModelDto> modelDtos = new ArrayList<>(providerModels.size());
            boolean isFreeProvider = Boolean.TRUE.equals(p.getIsFree());
            for (AiModel m : providerModels) {
                double perChar = isFreeProvider ? 0.0 : resolvePerCharCredits(m.getId(), p.getId());
                modelDtos.add(toModelDto(m, p, perChar));
            }

            List<VoiceCatalogDto.LanguageDto> languages = resolveLanguagesForProvider(p);
            List<String> emotions = parseProviderEmotions(p);
            List<VoiceCatalogDto.VoicePresetDto> voices = resolveCatalogVoices(p);

            providerDtos.add(VoiceCatalogDto.ProviderDto.builder()
                    .id(p.getId())
                    .name(p.getName())
                    .subtitle(p.getSubtitle())
                    .description(p.getDescription())
                    .logoUrl(p.getLogoUrl())
                    .avatarUrl(p.getEffectiveAvatarUrl())
                    .free(isFreeProvider)
                    .toneHex(p.getToneHex() != null ? p.getToneHex() : "#8ec8ff")
                    .speedMin(p.getSpeedMin() != null ? p.getSpeedMin() : 0.5)
                    .speedMax(p.getSpeedMax() != null ? p.getSpeedMax() : 2.0)
                    .speedDefault(p.getSpeedDefault() != null ? p.getSpeedDefault() : 1.0)
                    .speedStep(p.getSpeedStep() != null ? p.getSpeedStep() : 0.05)
                    .speedParamName(p.getSpeedParamName() != null ? p.getSpeedParamName() : "speed")
                    .supportsPitch(Boolean.TRUE.equals(p.getSupportsPitch()))
                    .pitchMin(p.getPitchMin() != null ? p.getPitchMin() : -12)
                    .pitchMax(p.getPitchMax() != null ? p.getPitchMax() : 12)
                    .pitchDefault(p.getPitchDefault() != null ? p.getPitchDefault() : 0)
                    .pitchStep(p.getPitchStep() != null ? p.getPitchStep() : 1)
                    .pitchParamName(p.getPitchParamName() != null ? p.getPitchParamName() : "pitch")
                    .supportsEmotions(Boolean.TRUE.equals(p.getSupportsEmotions()))
                    .emotions(emotions)
                    .models(modelDtos)
                    .voices(voices)
                    .languages(languages)
                    .build());
        }

        return VoiceCatalogDto.builder()
                .ready(!providerDtos.isEmpty())
                .providers(providerDtos)
                .build();
    }

    public VoiceCatalogDto.VoiceListResponse listVoices(
            String provider,
            boolean fetchAll,
            Integer page,
            Integer pageSize,
            String search
    ) {
        return listVoices(provider, fetchAll, page, pageSize, search, null, null, null, null, null);
    }

    public VoiceCatalogDto.VoiceListResponse listVoices(
            String provider,
            boolean fetchAll,
            Integer page,
            Integer pageSize,
            String search,
            String language,
            String gender,
            String age,
            String category,
            String sort
    ) {
        String normProvider = normalizeProviderId(provider);
        AiProvider providerEntity = aiProviderRepository.findById(normProvider).orElse(null);
        boolean isFree = providerEntity != null ? Boolean.TRUE.equals(providerEntity.getIsFree()) : normProvider.contains("free");
        int defaultPage = "minimax".equals(normProvider) ? 1 : 0;
        int effPage = page != null ? Math.max(0, page) : (isFree ? 0 : defaultPage);
        int effSize = pageSize != null ? Math.max(1, Math.min(100, pageSize)) : 50;
        String cleanSearch = search != null ? search.trim() : "";

        // 1. Check Admin-managed DB voices in ai_voices first
        List<AiVoice> storedVoices = aiVoiceRepository.findByAiProviderIdAndIsActiveTrueOrderBySortOrderAscIdAsc(normProvider);
        if (!storedVoices.isEmpty()) {
            List<VoiceCatalogDto.VoicePresetDto> mapped = storedVoices.stream()
                    .map(VoiceService::toVoicePresetDto)
                    .toList();
            List<VoiceCatalogDto.VoicePresetDto> filtered = applyVoiceFiltersAndSort(
                    filterBySearch(mapped, cleanSearch), language, gender, age, category, sort
            );
            int total = filtered.size();
            int startIdx = fetchAll ? 0 : Math.min(total, effPage * effSize);
            int endIdx = fetchAll ? total : Math.min(total, startIdx + effSize);
            List<VoiceCatalogDto.VoicePresetDto> slice = filtered.subList(startIdx, endIdx);
            return VoiceCatalogDto.VoiceListResponse.builder()
                    .provider(normProvider)
                    .source("database")
                    .voices(slice)
                    .hasMore(!fetchAll && endIdx < total)
                    .total(total)
                    .page(effPage)
                    .pageSize(effSize)
                    .build();
        }

        // 2. Fallback to live upstream /v1/voice/voices if gateway endpoint is configured and DB has no synced voices yet
        if (!isFree) {
            VoiceCatalogDto.VoiceListResponse upstream = fetchUpstreamVoicesPaged(
                    normProvider, fetchAll, effPage, effSize, cleanSearch, language, gender, age, category, sort);
            if (upstream != null) {
                return upstream;
            }
        }

        return VoiceCatalogDto.VoiceListResponse.builder()
                .provider(normProvider)
                .source("database")
                .voices(List.of())
                .hasMore(false)
                .total(0)
                .page(effPage)
                .pageSize(effSize)
                .build();
    }

    public List<VoiceCatalogDto.LanguageDto> fetchLanguages(String provider) {
        String normProvider = normalizeProviderId(provider);
        AiProvider providerEntity = aiProviderRepository.findById(normProvider).orElse(null);
        if (providerEntity != null) {
            return resolveLanguagesForProvider(providerEntity);
        }
        return CORE_LANGUAGES;
    }

    public VoiceQuoteResponse calculateQuote(VoiceQuoteRequest req) {
        return calculateQuote(null, req);
    }

    public VoiceQuoteResponse calculateQuote(User user, VoiceQuoteRequest req) {
        String providerId = normalizeProviderId(req.getProvider());
        String modelId = req.getModelId() != null ? req.getModelId().trim() : "";
        AiProvider provEntity = aiProviderRepository.findById(providerId).orElse(null);
        boolean isFree = (provEntity != null && Boolean.TRUE.equals(provEntity.getIsFree()))
                || providerId.contains("free")
                || "Leonix Free".equalsIgnoreCase(modelId);
        double rate = isFree ? 0.0 : resolvePerCharCredits(modelId, providerId);
        boolean exportSrt = !isFree && Boolean.TRUE.equals(req.getExportSrt());

        List<String> segs = req.getSegments() != null ? req.getSegments() : List.of();
        List<BigDecimal> segCosts = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        int totalChars = 0;
        boolean anyInputSrt = false;
        boolean anyCaptionsSurcharge = false;

        for (String seg : segs) {
            String raw = seg == null ? "" : seg.trim();
            boolean segIsSrt = isSrtContent(raw);
            if (segIsSrt) {
                anyInputSrt = true;
            }
            String spoken = segIsSrt ? extractSpokenTextFromSrt(raw) : raw;
            int chars = spoken.codePointCount(0, spoken.length());
            totalChars += chars;
            if (isFree || chars == 0) {
                segCosts.add(BigDecimal.ZERO);
                continue;
            }
            boolean applySurcharge = exportSrt && !segIsSrt;
            if (applySurcharge) {
                anyCaptionsSurcharge = true;
            }
            double rawUnits = chars * rate * (applySurcharge ? 1.15 : 1.0);
            long rounded = Math.max(1L, (long) Math.ceil(Math.max(0.0, rawUnits - 1e-9)));
            BigDecimal segCost = BigDecimal.valueOf(rounded).setScale(2, RoundingMode.HALF_UP);
            segCosts.add(segCost);
            total = total.add(segCost);
        }

        BigDecimal balance = user != null ? walletService.getOrCreateWallet(user).getAvailable() : null;
        return VoiceQuoteResponse.builder()
                .provider(providerId)
                .modelId(modelId)
                .totalCharacters(totalChars)
                .totalCredits(total)
                .includesCaptionsSurcharge(anyCaptionsSurcharge)
                .inputWasSrt(anyInputSrt)
                .availableBalance(balance)
                .segmentCredits(segCosts)
                .build();
    }

    public VoiceEnhanceEmotionsResponse enhanceEmotions(User user, VoiceEnhanceEmotionsRequest req) {
        String rawText = req.getText() != null ? req.getText().trim() : "";
        if (rawText.isEmpty()) {
            throw new IllegalArgumentException("Nội dung kịch bản không được để trống.");
        }
        if (marketingLlmHelper == null) {
            throw new IllegalStateException("Dịch vụ AI biên tập cảm xúc chưa được cấu hình.");
        }

        BigDecimal cost = new BigDecimal("99.00");
        if (marketingConfigService != null) {
            MarketingFeatureConfig cfg = marketingConfigService.getOrCreateConfig();
            if (cfg != null && cfg.getVoiceEmotionCost() != null) {
                cost = cfg.getVoiceEmotionCost();
            }
        }
        cost = cost.max(BigDecimal.ZERO);

        String jobUuid = "vemo_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        boolean charge = cost.compareTo(BigDecimal.ZERO) > 0;
        if (charge) {
            walletService.reserveCredits(user, cost, jobUuid);
        }

        try {
            String provider = req.getProvider() != null ? req.getProvider().toLowerCase(Locale.ROOT) : "leonix-free";
            String modelId = req.getModelId() != null ? req.getModelId().toLowerCase(Locale.ROOT) : "";
            boolean isElevenV3 = provider.contains("eleven") && modelId.contains("v3");
            boolean isSrt = isSrtContent(rawText);

            String tagRule = isElevenV3
                    ? "Được phép chèn nhẹ các tag biểu cảm hợp lệ cho Eleven v3 như [excited], [whispers], [laughs], [sighs], [curious], [calmly] ở đầu câu/đoạn phù hợp."
                    : "KHÔNG chèn các thẻ ngoặc vuông [...], thay vào đó tối ưu dấu câu ngắt nhịp tự nhiên (..., —, !, ?) và từ cảm thán nhẹ nhàng giúp giọng đọc truyền cảm hơn.";
            String srtRule = isSrt
                    ? "Nội dung là phụ đề SRT: GIỮ NGUYÊN 100% số thứ tự cue và dòng timestamp -->, chỉ biên tập phần lời thoại."
                    : "Giữ nguyên toàn bộ ý chính, số liệu, tên riêng và cấu trúc chia đoạn.";

            String sys = """
                    Bạn là đạo diễn lồng tiếng chuyên nghiệp cho hệ thống TTS tiếng Việt & đa ngôn ngữ.
                    Hãy biên tập lại kịch bản để tăng cảm xúc, nhịp nghỉ và độ cuốn hút khi đọc thành giọng nói.
                    %s
                    %s
                    Trả về DUY NHẤT JSON: { "enhancedText": "toàn bộ nội dung đã thêm cảm xúc..." }
                    """.formatted(tagRule, srtRule);

            String lang = (req.getLanguage() != null && !req.getLanguage().isBlank()) ? req.getLanguage() : "vi";
            ScriptLlmClient.RawCompletionResult raw = marketingLlmHelper.complete(sys, rawText, rawText, lang, 4096);
            JsonNode root = marketingLlmHelper.parseJsonResult(raw.text());
            String enhanced = root != null ? root.path("enhancedText").asText("").trim() : "";
            if (enhanced.isEmpty()) {
                String fallback = raw.text() != null ? raw.text().trim() : "";
                if (!fallback.isEmpty() && !fallback.startsWith("{")) {
                    enhanced = fallback;
                }
            }
            if (enhanced.isEmpty()) {
                throw new IllegalStateException("AI không tạo được nội dung biểu cảm hợp lệ.");
            }

            if (charge) {
                walletService.settleCredits(user, cost, jobUuid);
            }
            Wallet w = walletService.getOrCreateWallet(user);
            return VoiceEnhanceEmotionsResponse.builder()
                    .enhancedText(enhanced)
                    .costCredits(cost)
                    .availableBalance(w.getAvailable())
                    .build();
        } catch (RuntimeException ex) {
            if (charge) {
                try {
                    walletService.refundCredits(user, cost, jobUuid);
                } catch (Exception ignored) {
                }
            }
            throw ex;
        }
    }

    public VoiceQuoteResponse quoteDialogue(User user, VoiceDialogueRequest req) {
        List<VoiceDialogueRequest.DialogueTurn> turns = req != null && req.getTurns() != null ? req.getTurns() : List.of();
        boolean exportSrt = req != null && Boolean.TRUE.equals(req.getExportSrt());
        int totalChars = 0;
        BigDecimal totalCredits = BigDecimal.ZERO;
        List<BigDecimal> segCredits = new ArrayList<>(turns.size());
        boolean anySurcharge = false;

        for (VoiceDialogueRequest.DialogueTurn turn : turns) {
            String prov = turn.getProvider() != null ? turn.getProvider() : "leonix-free";
            VoiceQuoteResponse q = calculateQuote(null, VoiceQuoteRequest.builder()
                    .provider(prov)
                    .modelId(turn.getModelId())
                    .exportSrt(exportSrt)
                    .segments(List.of(turn.getText() != null ? turn.getText() : ""))
                    .build());
            totalChars += q.getTotalCharacters();
            BigDecimal turnCost = q.getTotalCredits() != null ? q.getTotalCredits() : BigDecimal.ZERO;
            segCredits.add(turnCost);
            totalCredits = totalCredits.add(turnCost);
            if (q.isIncludesCaptionsSurcharge()) {
                anySurcharge = true;
            }
        }

        BigDecimal balance = user != null ? walletService.getOrCreateWallet(user).getAvailable() : null;
        return VoiceQuoteResponse.builder()
                .provider("dialogue")
                .modelId("multi-speaker")
                .totalCharacters(totalChars)
                .totalCredits(totalCredits)
                .includesCaptionsSurcharge(anySurcharge)
                .inputWasSrt(false)
                .availableBalance(balance)
                .segmentCredits(segCredits)
                .build();
    }

    public VoiceDialogueResponse synthesizeDialogue(User user, VoiceDialogueRequest req) {
        List<VoiceDialogueRequest.DialogueTurn> turns = req.getTurns() != null ? req.getTurns() : List.of();
        if (turns.isEmpty()) {
            throw new IllegalArgumentException("Cần ít nhất 1 lượt hội thoại để tạo âm thanh.");
        }
        if (turns.size() > 100) {
            throw new IllegalArgumentException("Hội thoại hỗ trợ tối đa 100 lượt thoại mỗi lần.");
        }

        int totalChars = 0;
        for (VoiceDialogueRequest.DialogueTurn turn : turns) {
            String clean = turn.getText() != null ? turn.getText().trim() : "";
            totalChars += clean.codePointCount(0, clean.length());
        }
        if (totalChars > 20_000) {
            throw new IllegalArgumentException("Tổng nội dung hội thoại vượt quá giới hạn 20.000 ký tự.");
        }

        boolean exportSrt = Boolean.TRUE.equals(req.getExportSrt());
        double pauseSeconds = req.getPauseSeconds() != null ? Math.max(0.0, Math.min(3.0, req.getPauseSeconds())) : 0.35;

        List<VoiceDialogueResponse.TurnResult> results = new ArrayList<>();
        List<String> audioUrls = new ArrayList<>();
        double totalDuration = 0.0;
        BigDecimal totalCost = BigDecimal.ZERO;
        boolean anyFallback = false;
        boolean anySuccess = false;
        int failedCount = 0;
        String firstFailureMsg = null;

        for (int i = 0; i < turns.size(); i++) {
            VoiceDialogueRequest.DialogueTurn turn = turns.get(i);
            String speakerLabel = turn.getSpeakerName() != null && !turn.getSpeakerName().isBlank()
                    ? turn.getSpeakerName().trim() : ("Speaker " + (i + 1));
            try {
                VoiceSynthesizeResponse synth = synthesize(user, VoiceSynthesizeRequest.builder()
                        .provider(turn.getProvider() != null ? turn.getProvider() : "leonix-free")
                        .modelId(turn.getModelId())
                        .voiceId(turn.getVoiceId())
                        .languageCode(turn.getLanguageCode() != null ? turn.getLanguageCode() : "vi")
                        .text(turn.getText())
                        .speed(turn.getSpeed())
                        .pitch(turn.getPitch())
                        .emotion(turn.getEmotion())
                        .exportSrt(exportSrt)
                        .build());

                results.add(VoiceDialogueResponse.TurnResult.builder()
                        .index(i)
                        .speakerName(speakerLabel)
                        .status("COMPLETED")
                        .audioUrl(synth.getAudioUrl())
                        .durationSeconds(synth.getDurationSeconds())
                        .costCredits(synth.getCostCredits() != null ? synth.getCostCredits() : BigDecimal.ZERO)
                        .timedFallback(synth.isTimedFallback())
                        .note(synth.getNote())
                        .build());

                anySuccess = true;
                if (synth.getAudioUrl() != null && !synth.getAudioUrl().isBlank()) {
                    audioUrls.add(synth.getAudioUrl());
                }
                totalDuration += synth.getDurationSeconds();
                if (synth.getCostCredits() != null) {
                    totalCost = totalCost.add(synth.getCostCredits());
                }
                if (synth.isTimedFallback()) {
                    anyFallback = true;
                }
            } catch (Exception ex) {
                failedCount++;
                if (firstFailureMsg == null) {
                    firstFailureMsg = ex.getMessage();
                }
                results.add(VoiceDialogueResponse.TurnResult.builder()
                        .index(i)
                        .speakerName(speakerLabel)
                        .status("FAILED")
                        .errorMessage(PublicErrorMessages.GENERATION_FAILED)
                        .durationSeconds(0.0)
                        .costCredits(BigDecimal.ZERO)
                        .build());
            }
        }

        if (!anySuccess && firstFailureMsg != null) {
            throw new IllegalStateException(firstFailureMsg);
        }

        String mergedUrl = null;
        if (failedCount == 0 && Boolean.TRUE.equals(req.getMergeAudio()) && !audioUrls.isEmpty()) {
            if (audioUrls.size() == 1) {
                mergedUrl = audioUrls.get(0);
            } else if (ffmpegMediaService != null && ffmpegMediaService.isAvailable()) {
                FfmpegMediaService.MixOutcome mergeOut = ffmpegMediaService.mergeDialogueAudio(
                        audioUrls, pauseSeconds, req.getName());
                if (mergeOut.success()) {
                    mergedUrl = mergeOut.outputUrl();
                    totalDuration += pauseSeconds * (audioUrls.size() - 1);
                }
            }
        }

        String transcriptSrt = null;
        if (exportSrt && failedCount == 0) {
            transcriptSrt = buildDialogueSrt(turns, results, pauseSeconds);
        }

        String recordedJobUuid = null;
        if (mergedUrl != null && aiJobService != null) {
            VoiceDialogueRequest.DialogueTurn firstTurn = turns.get(0);
            String summaryPrompt = turns.stream()
                    .map(t -> (t.getSpeakerName() != null ? t.getSpeakerName() + ": " : "") + t.getText())
                    .collect(java.util.stream.Collectors.joining("\n"));
            AiJobResponse jobResp = aiJobService.recordCompletedLocalJob(
                    user,
                    "VOICE",
                    "dialogue",
                    firstTurn.getModelId(),
                    firstTurn.getProvider(),
                    req.getName() != null && !req.getName().isBlank() ? req.getName().trim() + "\n" + summaryPrompt : summaryPrompt,
                    mergedUrl,
                    transcriptSrt,
                    totalCost
            );
            if (jobResp != null) {
                recordedJobUuid = jobResp.getJobUuid();
            }
        }

        Wallet w = walletService.getOrCreateWallet(user);
        return VoiceDialogueResponse.builder()
                .jobUuid(recordedJobUuid)
                .mergedAudioUrl(mergedUrl)
                .transcriptSrt(transcriptSrt)
                .totalCharacters(totalChars)
                .includesCaptionsSurcharge(exportSrt && totalCost.signum() > 0)
                .totalDurationSeconds(totalDuration)
                .totalCostCredits(totalCost)
                .availableBalance(w.getAvailable())
                .timedFallback(anyFallback)
                .turns(results)
                .build();
    }

    private static String buildDialogueSrt(
            List<VoiceDialogueRequest.DialogueTurn> turns,
            List<VoiceDialogueResponse.TurnResult> results,
            double pauseSeconds
    ) {
        StringBuilder sb = new StringBuilder();
        double cursorSec = 0.0;
        int cue = 1;
        for (int i = 0; i < results.size(); i++) {
            VoiceDialogueResponse.TurnResult r = results.get(i);
            String lineText = i < turns.size() && turns.get(i).getText() != null
                    ? turns.get(i).getText().trim()
                    : "";
            if (lineText.isEmpty()) {
                continue;
            }
            double dur = Math.max(0.4, r.getDurationSeconds());
            double endSec = cursorSec + dur;
            sb.append(cue++).append('\n')
                    .append(formatSrtTime(cursorSec)).append(" --> ").append(formatSrtTime(endSec)).append('\n')
                    .append(r.getSpeakerName()).append(": ").append(lineText).append("\n\n");
            cursorSec = endSec + pauseSeconds;
        }
        return sb.toString().trim();
    }

    public static String formatSrtTime(double totalSeconds) {
        long msTotal = Math.max(0L, Math.round(totalSeconds * 1000.0));
        long hours = msTotal / 3_600_000L;
        long mins = (msTotal % 3_600_000L) / 60_000L;
        long secs = (msTotal % 60_000L) / 1000L;
        long ms = msTotal % 1000L;
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, mins, secs, ms);
    }

    public VoiceSynthesizeResponse synthesize(User user, VoiceSynthesizeRequest req) {
        String provider = normalizeProviderId(req.getProvider());
        String modelId = req.getModelId() != null && !req.getModelId().isBlank() ? req.getModelId().trim() : "Leonix Free";
        String cleanText = req.getText().trim();

        AiProvider provEntity = aiProviderRepository.findById(provider).orElse(null);
        double clampedSpeed = clampSpeedForProvider(provEntity, req.getSpeed());
        double clampedPitch = clampPitchForProvider(provEntity, req.getPitch());
        double estSeconds = estimateSpeechDurationSeconds(cleanText, clampedSpeed);

        String resolvedGatewayModelId = resolveActiveVoiceGatewayModelId(modelId, provider);
        boolean hasActiveGatewayUpstream = resolvedGatewayModelId != null;
        boolean isFreeProvider = (provEntity != null && Boolean.TRUE.equals(provEntity.getIsFree()))
                || provider.contains("free")
                || "Leonix Free".equalsIgnoreCase(modelId);
        String effectiveLang = (req.getLanguageCode() != null && !req.getLanguageCode().isBlank())
                ? req.getLanguageCode().trim()
                : "vi";
        if (!isFreeProvider && !VoiceModelHelper.isLanguageSupported(modelId, provider, effectiveLang)) {
            throw new IllegalArgumentException(VoiceModelHelper.unsupportedLanguageError(modelId, provider, effectiveLang));
        }

        if (hasActiveGatewayUpstream) {
            AiJobResponse job = aiJobService.createVoiceJob(user, CreateVoiceJobRequest.builder()
                    .provider(provider)
                    .model(resolvedGatewayModelId)
                    .text(cleanText)
                    .voiceId(req.getVoiceId())
                    .language(req.getLanguageCode())
                    .speed(clampedSpeed)
                    .pitch(clampedPitch)
                    .emotion(req.getEmotion())
                    .exportSrt(req.getExportSrt())
                    .projectId(req.getProjectId())
                    .build());

            int attempts = 0;
            while (("QUEUED".equalsIgnoreCase(job.getStatus()) || "PROCESSING".equalsIgnoreCase(job.getStatus()))
                    && attempts < 40) {
                attempts++;
                try {
                    Thread.sleep(1500L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
                aiJobPollingScheduler.pollJobByUuid(job.getJobUuid());
                job = aiJobService.getJob(user, job.getJobUuid());
            }

            if ("FAILED".equalsIgnoreCase(job.getStatus())) {
                if (!isFreeProvider) {
                    throw new IllegalStateException(
                            job.getErrorMessage() != null ? job.getErrorMessage() : "Tạo giọng nói thất bại.");
                }
            } else if ("COMPLETED".equalsIgnoreCase(job.getStatus())
                    && job.getOutputUrl() != null && !job.getOutputUrl().isBlank()) {
                double resolvedDuration = resolveDurationFromSrtOrEstimate(job.getTranscriptSrt(), estSeconds);
                Wallet w = walletService.getOrCreateWallet(user);
                return VoiceSynthesizeResponse.builder()
                        .jobUuid(job.getJobUuid())
                        .audioUrl(job.getOutputUrl())
                        .srtContent(job.getTranscriptSrt())
                        .durationSeconds(resolvedDuration)
                        .costCredits(job.getCostCredits() != null ? job.getCostCredits() : BigDecimal.ZERO)
                        .availableBalance(w.getAvailable())
                        .timedFallback(false)
                        .build();
            } else if (!isFreeProvider) {
                throw new IllegalStateException("Quá thời gian chờ tổng hợp giọng nói từ upstream.");
            }
        } else if (!isFreeProvider) {
            throw new IllegalArgumentException(
                    "Model giọng nói '" + modelId + "' chưa có Upstream Node hoạt động trong Admin > AI Gateway. Vui lòng chọn nhà cung cấp Free hoặc cấu hình node TTS.");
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

    private List<VoiceCatalogDto.VoicePresetDto> resolveCatalogVoices(AiProvider p) {
        List<AiVoice> dbVoices = aiVoiceRepository.findByAiProviderIdAndIsActiveTrueOrderBySortOrderAscIdAsc(p.getId());
        if (!dbVoices.isEmpty()) {
            return dbVoices.stream()
                    .limit(50)
                    .map(VoiceService::toVoicePresetDto)
                    .toList();
        }
        if (!Boolean.TRUE.equals(p.getIsFree())) {
            int defaultPage = "minimax".equals(p.getId()) ? 1 : 0;
            VoiceCatalogDto.VoiceListResponse upstream = fetchUpstreamVoicesPaged(
                    p.getId(), false, defaultPage, 50, "", null, null, null, null, null);
            if (upstream != null && upstream.getVoices() != null) {
                return upstream.getVoices();
            }
        }
        return List.of();
    }

    private VoiceCatalogDto.VoiceListResponse fetchUpstreamVoicesPaged(
            String normProvider,
            boolean fetchAll,
            int effPage,
            int effSize,
            String cleanSearch,
            String language,
            String gender,
            String age,
            String category,
            String sort
    ) {
        String cacheKey = normProvider + "|" + (fetchAll ? "1" : "0") + "|" + effPage + "|" + effSize + "|" + cleanSearch.toLowerCase(Locale.ROOT);
        CacheEntry<VoiceCatalogDto.VoiceListResponse> cached = upstreamVoicesCache.get(cacheKey);
        VoiceCatalogDto.VoiceListResponse baseResp = (cached != null && cached.expiresAtMs() > System.currentTimeMillis())
                ? cached.value()
                : null;

        if (baseResp == null) {
            UpstreamVoiceEndpointInfo info = findVoiceUpstreamInfo(normProvider);
            if (info != null) {
                try {
                    UriComponentsBuilder ub = UriComponentsBuilder.fromHttpUrl(info.baseVoiceUrl() + "/voices")
                            .queryParam("provider", normProvider)
                            .queryParam("all", fetchAll ? 1 : 0)
                            .queryParam("page", effPage)
                            .queryParam("page_size", effSize);
                    if (!cleanSearch.isEmpty()) {
                        ub.queryParam("search", cleanSearch);
                    }

                    JsonNode root = exchangeJsonGet(ub.build().encode().toUri(), info.apiKey());
                    if (root != null && root.has("voices") && root.get("voices").isArray()) {
                        List<VoiceCatalogDto.VoicePresetDto> voices = new ArrayList<>();
                        for (JsonNode v : root.get("voices")) {
                            String vid = firstNonBlank(v, "voice_id", "voiceId", "id");
                            String vname = firstNonBlank(v, "name", "display_name", "title");
                            if (vid == null || vid.isBlank()) {
                                continue;
                            }
                            String lang = firstNonBlank(v, "language", "languageCode", "lang");
                            String vGender = firstNonBlank(v, "gender");
                            String vAge = firstNonBlank(v, "age");
                            String vCategory = firstNonBlank(v, "category", "use_case", "accent");
                            String rawPreview = firstNonBlank(v, "preview_url", "previewUrl", "sample_url", "audio_url");
                            String rawPreviewImg = firstNonBlank(v, "preview_image_url", "previewImageUrl", "avatar_url", "avatarUrl", "image_url", "imageUrl", "thumbnail_url", "cover_url");
                            if (rawPreviewImg == null && isImageUrl(rawPreview)) {
                                rawPreviewImg = rawPreview;
                            }
                            String tag = buildVoiceTag(v, lang, vGender, vCategory);
                            voices.add(VoiceCatalogDto.VoicePresetDto.builder()
                                    .id(vid)
                                    .name(vname != null ? vname : vid)
                                    .language(lang != null ? lang : "")
                                    .gender(vGender != null ? vGender : "")
                                    .age(vAge != null ? vAge : "")
                                    .category(vCategory != null ? vCategory : "")
                                    .tag(tag)
                                    .description(firstNonBlank(v, "description"))
                                    .previewUrl(rawPreview)
                                    .previewImageUrl(rawPreviewImg)
                                    .source("upstream")
                                    .build());
                        }

                        boolean hasMore = root.path("hasMore").asBoolean(false);
                        int total = root.path("total").asInt(voices.size());
                        int respPage = root.path("page").asInt(effPage);
                        int respPageSize = root.path("pageSize").asInt(effSize);
                        baseResp = VoiceCatalogDto.VoiceListResponse.builder()
                                .provider(normProvider)
                                .source("upstream")
                                .voices(voices)
                                .hasMore(hasMore)
                                .total(total)
                                .page(respPage)
                                .pageSize(respPageSize)
                                .build();
                        upstreamVoicesCache.put(cacheKey, new CacheEntry<>(baseResp, System.currentTimeMillis() + CACHE_TTL_MS));
                    }
                } catch (Exception ex) {
                    log.warn("Failed fetching upstream /v1/voice/voices for provider {}: {}", normProvider, ex.getMessage());
                }
            }
        }

        if (baseResp == null) {
            return null;
        }
        boolean hasFilters = isNotBlank(language) || isNotBlank(gender) || isNotBlank(age)
                || isNotBlank(category) || "newest".equalsIgnoreCase(sort);
        if (!hasFilters) {
            return baseResp;
        }
        List<VoiceCatalogDto.VoicePresetDto> filtered = applyVoiceFiltersAndSort(
                baseResp.getVoices(), language, gender, age, category, sort
        );
        return VoiceCatalogDto.VoiceListResponse.builder()
                .provider(baseResp.getProvider())
                .source(baseResp.getSource())
                .voices(filtered)
                .hasMore(baseResp.isHasMore())
                .total(filtered.size())
                .page(baseResp.getPage())
                .pageSize(baseResp.getPageSize())
                .build();
    }

    private List<VoiceCatalogDto.LanguageDto> resolveLanguagesForProvider(AiProvider p) {
        if (p.getLanguagesJson() != null && !p.getLanguagesJson().isBlank()) {
            try {
                List<VoiceCatalogDto.LanguageDto> parsed = objectMapper.readValue(
                        p.getLanguagesJson(),
                        new TypeReference<List<VoiceCatalogDto.LanguageDto>>() {}
                );
                if (parsed != null && !parsed.isEmpty()) {
                    return parsed;
                }
            } catch (Exception ignored) {
            }
        }

        if (Boolean.TRUE.equals(p.getIsFree())) {
            return CORE_LANGUAGES.subList(0, 2);
        }

        CacheEntry<List<VoiceCatalogDto.LanguageDto>> cached = upstreamLanguagesCache.get(p.getId());
        if (cached != null && cached.expiresAtMs() > System.currentTimeMillis()) {
            return cached.value();
        }

        UpstreamVoiceEndpointInfo info = findVoiceUpstreamInfo(p.getId());
        if (info != null) {
            try {
                URI uri = UriComponentsBuilder.fromHttpUrl(info.baseVoiceUrl() + "/languages")
                        .queryParam("provider", p.getId())
                        .build()
                        .encode()
                        .toUri();
                JsonNode root = exchangeJsonGet(uri, info.apiKey());
                JsonNode arr = root != null && root.isArray() ? root
                        : (root != null && root.has("languages") && root.get("languages").isArray() ? root.get("languages")
                        : (root != null && root.has("data") && root.get("data").isArray() ? root.get("data") : null));
                if (arr != null && !arr.isEmpty()) {
                    List<VoiceCatalogDto.LanguageDto> langs = new ArrayList<>();
                    for (JsonNode item : arr) {
                        if (item.isTextual()) {
                            String code = item.asText();
                            langs.add(new VoiceCatalogDto.LanguageDto(code, code));
                        } else if (item.isObject()) {
                            String code = firstNonBlank(item, "code", "language_id", "languageCode", "id");
                            String label = firstNonBlank(item, "name", "label", "native_name");
                            if (code != null && !code.isBlank()) {
                                langs.add(new VoiceCatalogDto.LanguageDto(code, label != null ? label : code));
                            }
                        }
                    }
                    if (!langs.isEmpty()) {
                        upstreamLanguagesCache.put(p.getId(), new CacheEntry<>(langs, System.currentTimeMillis() + CACHE_TTL_MS));
                        return langs;
                    }
                }
            } catch (Exception ex) {
                log.warn("Failed fetching upstream /v1/voice/languages for provider {}: {}", p.getId(), ex.getMessage());
            }
        }
        return CORE_LANGUAGES;
    }

    private List<String> parseProviderEmotions(AiProvider p) {
        if (!Boolean.TRUE.equals(p.getSupportsEmotions())) {
            return List.of();
        }
        if (p.getEmotionsJson() != null && !p.getEmotionsJson().isBlank()) {
            try {
                List<String> parsed = objectMapper.readValue(p.getEmotionsJson(), new TypeReference<List<String>>() {});
                if (parsed != null && !parsed.isEmpty()) {
                    return parsed;
                }
            } catch (Exception ignored) {
            }
        }
        return List.of("None", "Happy", "Sad", "Angry", "Calm");
    }

    private VoiceCatalogDto.ModelDto toModelDto(AiModel m, AiProvider p, double perChar) {
        boolean modelSupportsEmotions = Boolean.TRUE.equals(p.getSupportsEmotions())
                && (!"elevenlabs".equalsIgnoreCase(p.getId()) || m.getId().toLowerCase(Locale.ROOT).contains("v3"));
        boolean modelSupportsSrt = !Boolean.TRUE.equals(p.getIsFree());
        String desc = "Mô hình " + p.getName() + " (" + m.getId() + ")";
        List<String> supportedLanguages = VoiceModelHelper.supportedLanguagesForModel(m.getId(), p.getId());
        List<String> unsupportedLanguages = VoiceModelHelper.unsupportedLanguagesForModel(m.getId(), p.getId());
        if (m.getCapabilities() != null && !m.getCapabilities().isBlank()) {
            try {
                JsonNode caps = objectMapper.readTree(m.getCapabilities());
                if (caps.has("description") && caps.get("description").isTextual()) {
                    desc = caps.get("description").asText();
                }
                if (caps.has("supportsEmotions") && caps.get("supportsEmotions").isBoolean()) {
                    modelSupportsEmotions = caps.get("supportsEmotions").asBoolean();
                }
                if (caps.has("supportsSrt") && caps.get("supportsSrt").isBoolean()) {
                    modelSupportsSrt = caps.get("supportsSrt").asBoolean();
                }
                if (caps.has("supportedLanguages") && caps.get("supportedLanguages").isArray()) {
                    supportedLanguages = objectMapper.convertValue(caps.get("supportedLanguages"), new TypeReference<List<String>>() {});
                }
                if (caps.has("unsupportedLanguages") && caps.get("unsupportedLanguages").isArray()) {
                    unsupportedLanguages = objectMapper.convertValue(caps.get("unsupportedLanguages"), new TypeReference<List<String>>() {});
                }
            } catch (Exception ignored) {
            }
        }
        String effectiveAvatar = (m.getAvatarUrl() != null && !m.getAvatarUrl().isBlank())
                ? m.getAvatarUrl()
                : p.getEffectiveAvatarUrl();
        return VoiceCatalogDto.ModelDto.builder()
                .id(m.getId())
                .name(m.getName())
                .description(desc)
                .avatarUrl(effectiveAvatar)
                .previewUrl(effectiveAvatar)
                .creditsPerChar(perChar)
                .supportsEmotions(modelSupportsEmotions)
                .supportsSrt(modelSupportsSrt)
                .supportedLanguages(supportedLanguages.isEmpty() ? null : supportedLanguages)
                .unsupportedLanguages(unsupportedLanguages.isEmpty() ? null : unsupportedLanguages)
                .build();
    }

    static VoiceCatalogDto.VoicePresetDto toVoicePresetDto(AiVoice v) {
        String imgUrl = v.getPreviewImageUrl();
        if ((imgUrl == null || imgUrl.isBlank()) && isImageUrl(v.getPreviewUrl())) {
            imgUrl = v.getPreviewUrl();
        }
        return VoiceCatalogDto.VoicePresetDto.builder()
                .id(v.getVoiceId())
                .name(v.getName())
                .language(v.getLanguage() != null ? v.getLanguage() : "")
                .gender(v.getGender() != null ? v.getGender() : "")
                .age(v.getAge() != null ? v.getAge() : "")
                .category(v.getCategory() != null ? v.getCategory() : "")
                .tag(v.getTag() != null ? v.getTag() : buildSimpleTag(v.getLanguage(), v.getGender(), v.getCategory()))
                .description(v.getDescription())
                .previewUrl(v.getPreviewUrl())
                .previewImageUrl(imgUrl)
                .defaultSpeed(v.getDefaultSpeed())
                .defaultPitch(v.getDefaultPitch())
                .isDefault(Boolean.TRUE.equals(v.getIsDefault()))
                .source(v.getSource())
                .build();
    }

    private String resolveActiveVoiceGatewayModelId(String modelId, String provider) {
        if (modelId == null || modelId.isBlank()) {
            return null;
        }
        if (hasDirectActiveVoiceGateway(modelId)) {
            return modelId;
        }
        String normProvider = normalizeProviderId(provider);
        String targetUpstreamId = VoiceModelHelper.resolveUpstreamVoiceModelId(modelId, normProvider);
        List<AiModel> voiceModels = aiModelRepository.findByServiceTypeAndIsActiveTrueOrderByDisplayOrderAsc("VOICE");
        if (voiceModels != null) {
            for (AiModel m : voiceModels) {
                String mProv = VoiceModelHelper.resolveVoiceProvider(m, null);
                if (!mProv.equalsIgnoreCase(normProvider)) {
                    continue;
                }
                String mUpstreamId = VoiceModelHelper.resolveUpstreamVoiceModelId(m.getId(), mProv);
                if ((mUpstreamId.equalsIgnoreCase(targetUpstreamId) || m.getId().equalsIgnoreCase(modelId))
                        && hasDirectActiveVoiceGateway(m.getId())) {
                    return m.getId();
                }
            }
        }
        return null;
    }

    private boolean hasDirectActiveVoiceGateway(String modelId) {
        return aiModelRepository.findById(modelId)
                .map(m -> aiCapabilityRepository.findByModelIdAndIsActiveTrue(m.getId()).stream()
                        .anyMatch(c -> "tts".equalsIgnoreCase(c.getCapabilityCode())
                                && c.getDispatchGroup() != null
                                && !aiUpstreamEndpointRepository
                                        .findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(c.getDispatchGroup().getId())
                                        .isEmpty()))
                .orElse(false);
    }

    private record UpstreamVoiceEndpointInfo(String baseVoiceUrl, String apiKey) {}

    private UpstreamVoiceEndpointInfo findVoiceUpstreamInfo(String provider) {
        boolean allowJencaFallback = "elevenlabs".equalsIgnoreCase(provider) || "minimax".equalsIgnoreCase(provider);
        return findVoiceUpstreamInfo(provider, allowJencaFallback);
    }

    private UpstreamVoiceEndpointInfo findVoiceUpstreamInfo(String provider, boolean allowCrossProviderFallback) {
        List<AiModel> voiceModels = aiModelRepository.findByServiceTypeAndIsActiveTrueOrderByDisplayOrderAsc("VOICE");
        AiUpstreamEndpoint fallbackMatch = null;
        for (AiModel m : voiceModels) {
            List<AiCapability> caps = aiCapabilityRepository.findByModelIdAndIsActiveTrue(m.getId());
            for (AiCapability cap : caps) {
                if (!"tts".equalsIgnoreCase(cap.getCapabilityCode()) || cap.getDispatchGroup() == null) {
                    continue;
                }
                List<AiUpstreamEndpoint> eps = aiUpstreamEndpointRepository
                        .findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(cap.getDispatchGroup().getId());
                for (AiUpstreamEndpoint ep : eps) {
                    String base = deriveVoiceApiBaseUrl(ep.getEndpointUrl());
                    if (base == null || ep.getApiKeyEncrypted() == null || ep.getApiKeyEncrypted().isBlank()) {
                        continue;
                    }
                    if (VoiceModelHelper.resolveVoiceProvider(m, null).equalsIgnoreCase(provider)) {
                        return new UpstreamVoiceEndpointInfo(base, ep.getApiKeyEncrypted());
                    }
                    if (allowCrossProviderFallback && fallbackMatch == null) {
                        fallbackMatch = ep;
                    }
                }
            }
        }
        if (allowCrossProviderFallback && fallbackMatch != null) {
            return new UpstreamVoiceEndpointInfo(deriveVoiceApiBaseUrl(fallbackMatch.getEndpointUrl()), fallbackMatch.getApiKeyEncrypted());
        }
        return null;
    }

    static String deriveVoiceApiBaseUrl(String endpointUrl) {
        if (endpointUrl == null || endpointUrl.isBlank()) {
            return null;
        }
        String trimmed = endpointUrl.trim();
        if (!(trimmed.startsWith("http://") || trimmed.startsWith("https://"))) {
            return null;
        }
        int ttsIdx = trimmed.indexOf("/v1/voice/tts");
        if (ttsIdx > 0) {
            return trimmed.substring(0, ttsIdx) + "/v1/voice";
        }
        int voiceIdx = trimmed.indexOf("/v1/voice");
        if (voiceIdx > 0) {
            return trimmed.substring(0, voiceIdx) + "/v1/voice";
        }
        return null;
    }

    private JsonNode exchangeJsonGet(URI uri, String apiKey) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        headers.setBearerAuth(apiKey);
        ResponseEntity<String> res = restTemplate.exchange(uri, HttpMethod.GET, new HttpEntity<>(headers), String.class);
        if (res.getBody() == null || res.getBody().isBlank()) {
            return null;
        }
        return objectMapper.readTree(res.getBody());
    }

    private static List<VoiceCatalogDto.VoicePresetDto> filterBySearch(
            List<VoiceCatalogDto.VoicePresetDto> source,
            String search
    ) {
        if (search == null || search.isBlank()) {
            return source;
        }
        String q = search.toLowerCase(Locale.ROOT);
        return source.stream()
                .filter(v -> v.getName().toLowerCase(Locale.ROOT).contains(q)
                        || v.getId().toLowerCase(Locale.ROOT).contains(q)
                        || (v.getTag() != null && v.getTag().toLowerCase(Locale.ROOT).contains(q)))
                .toList();
    }

    private static List<VoiceCatalogDto.VoicePresetDto> applyVoiceFiltersAndSort(
            List<VoiceCatalogDto.VoicePresetDto> source,
            String language,
            String gender,
            String age,
            String category,
            String sort
    ) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        List<VoiceCatalogDto.VoicePresetDto> filtered = new ArrayList<>();
        for (VoiceCatalogDto.VoicePresetDto v : source) {
            if (isNotBlank(language) && !matchesFilter(v.getLanguage(), language)) continue;
            if (isNotBlank(gender) && !matchesFilter(v.getGender(), gender)) continue;
            if (isNotBlank(age) && !matchesFilter(v.getAge(), age)) continue;
            if (isNotBlank(category) && !matchesFilter(v.getCategory(), category)) continue;
            filtered.add(v);
        }
        if ("newest".equalsIgnoreCase(sort) && filtered.size() > 1) {
            Collections.reverse(filtered);
        }
        return filtered;
    }

    private static boolean matchesFilter(String fieldValue, String filterValue) {
        if (filterValue == null || filterValue.isBlank() || "all".equalsIgnoreCase(filterValue.trim())) {
            return true;
        }
        if (fieldValue == null || fieldValue.isBlank()) {
            return false;
        }
        return fieldValue.trim().toLowerCase(Locale.ROOT).contains(filterValue.trim().toLowerCase(Locale.ROOT));
    }

    private static boolean isNotBlank(String val) {
        return val != null && !val.isBlank() && !"all".equalsIgnoreCase(val.trim());
    }

    static boolean isImageUrl(String url) {
        return url != null && IMAGE_URL_PATTERN.matcher(url.trim()).matches();
    }

    static boolean isSrtContent(String raw) {
        return raw != null && !raw.isBlank() && SRT_RANGE_PATTERN.matcher(raw).find();
    }

    static String extractSpokenTextFromSrt(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String[] lines = raw.replace("\r\n", "\n").split("\n");
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.matches("^\\d+$") || SRT_RANGE_PATTERN.matcher(trimmed).find()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(trimmed);
        }
        return sb.toString().trim();
    }

    static String normalizeProviderId(String raw) {
        if (raw == null || raw.isBlank()) {
            return "leonix-free";
        }
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        if ("free".equals(lower)) {
            return "leonix-free";
        }
        return lower;
    }

    private static double clampSpeedForProvider(AiProvider p, Double requestedSpeed) {
        double min = p != null && p.getSpeedMin() != null ? p.getSpeedMin() : 0.5;
        double max = p != null && p.getSpeedMax() != null ? p.getSpeedMax() : 2.0;
        double def = p != null && p.getSpeedDefault() != null ? p.getSpeedDefault() : 1.0;
        double val = requestedSpeed != null ? requestedSpeed : def;
        return Math.max(min, Math.min(max, val));
    }

    private static double clampPitchForProvider(AiProvider p, Double requestedPitch) {
        if (p != null && !Boolean.TRUE.equals(p.getSupportsPitch())) {
            return 0.0;
        }
        int min = p != null && p.getPitchMin() != null ? p.getPitchMin() : -12;
        int max = p != null && p.getPitchMax() != null ? p.getPitchMax() : 12;
        int def = p != null && p.getPitchDefault() != null ? p.getPitchDefault() : 0;
        double val = requestedPitch != null ? requestedPitch : def;
        return Math.max(min, Math.min(max, val));
    }

    private static String firstNonBlank(JsonNode node, String... keys) {
        if (node == null) return null;
        for (String key : keys) {
            JsonNode child = node.get(key);
            if (child != null && child.isTextual() && !child.asText().isBlank()) {
                return child.asText().trim();
            }
        }
        return null;
    }

    private static String buildVoiceTag(JsonNode node, String lang, String gender, String category) {
        String tag = buildSimpleTag(lang, gender, category);
        String desc = firstNonBlank(node, "description", "accent");
        return tag.isEmpty() && desc != null ? desc : tag;
    }

    private static String buildSimpleTag(String lang, String gender, String category) {
        StringBuilder sb = new StringBuilder();
        if (gender != null && !gender.isBlank()) sb.append(gender);
        if (lang != null && !lang.isBlank()) {
            if (!sb.isEmpty()) sb.append(" · ");
            sb.append(lang.toUpperCase(Locale.ROOT));
        }
        if (category != null && !category.isBlank()) {
            if (!sb.isEmpty()) sb.append(" · ");
            sb.append(category);
        }
        return sb.toString();
    }

    private static double resolveDurationFromSrtOrEstimate(String srt, double fallbackSeconds) {
        if (srt == null || srt.isBlank()) {
            return fallbackSeconds;
        }
        Matcher m = SRT_TIMESTAMP_PATTERN.matcher(srt);
        double maxSec = 0.0;
        while (m.find()) {
            int h = Integer.parseInt(m.group(1));
            int min = Integer.parseInt(m.group(2));
            int s = Integer.parseInt(m.group(3));
            int ms = Integer.parseInt(m.group(4));
            double total = h * 3600.0 + min * 60.0 + s + ms / 1000.0;
            if (total > maxSec) {
                maxSec = total;
            }
        }
        return maxSec > 0.2 ? maxSec : fallbackSeconds;
    }

    private double resolvePerCharCredits(String modelId, String providerLower) {
        if (modelId != null && !modelId.isBlank()) {
            List<AiModelPricing> tiers = aiModelPricingRepository.findByModelId(modelId);
            if (tiers != null && !tiers.isEmpty()) {
                AiModelPricing p = tiers.get(0);
                if ("PER_1K_CHARS".equalsIgnoreCase(p.getPriceUnit()) && p.getSellPrice() != null) {
                    return p.getSellPrice().doubleValue() / 1000.0;
                }
            }
        }
        String lower = modelId != null ? modelId.toLowerCase(Locale.ROOT) : "";
        if (lower.contains("flash") || (lower.contains("turbo") && providerLower.contains("eleven"))) {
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
