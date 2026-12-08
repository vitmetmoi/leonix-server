package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.gateway.AiCapability;
import com.example.myapp.features.gateway.AiCapabilityRepository;
import com.example.myapp.features.gateway.AiModel;
import com.example.myapp.features.gateway.AiModelPricing;
import com.example.myapp.features.gateway.AiModelPricingRepository;
import com.example.myapp.features.gateway.AiModelRepository;
import com.example.myapp.features.gateway.AiUpstreamEndpoint;
import com.example.myapp.features.gateway.AiUpstreamEndpointRepository;
import com.example.myapp.features.gateway.VoiceModelHelper;
import com.example.myapp.features.generator.AiJobPollingScheduler;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.generator.dto.CreateVoiceJobRequest;
import com.example.myapp.features.marketing.dto.*;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
@RequiredArgsConstructor
@Slf4j
public class ShortVideoVoiceService {

    private static final long CACHE_TTL_MS = 5 * 60 * 1000L;
    private static final Pattern SRT_TIMESTAMP_PATTERN = Pattern.compile("(\\d{2}):(\\d{2}):(\\d{2}),(\\d{3})");

    private final AiModelRepository aiModelRepository;
    private final AiCapabilityRepository aiCapabilityRepository;
    private final AiModelPricingRepository aiModelPricingRepository;
    private final AiUpstreamEndpointRepository aiUpstreamEndpointRepository;
    private final AiJobService aiJobService;
    private final AiJobPollingScheduler aiJobPollingScheduler;
    private final FfmpegMediaService ffmpegMediaService;
    private final WalletService walletService;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    private record CacheEntry<T>(T value, long expiresAtMs) {}

    private final Map<String, CacheEntry<List<VoiceCatalogDto.ModelDto>>> upstreamModelsCache = new ConcurrentHashMap<>();
    private final Map<String, CacheEntry<List<VoiceCatalogDto.LanguageDto>>> upstreamLanguagesCache = new ConcurrentHashMap<>();
    private final Map<String, CacheEntry<VoiceCatalogDto.VoiceListResponse>> upstreamVoicesCache = new ConcurrentHashMap<>();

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
            new VoiceCatalogDto.VoicePresetDto("ngoc_lam", "Ngọc Lam", "vi", "Female", "Young", "Conversational", "Nữ miền Bắc · Truyền cảm", null),
            new VoiceCatalogDto.VoicePresetDto("nam_khanh", "Nam Khánh", "vi", "Male", "Middle-aged", "Narration", "Nam miền Nam · Trầm ấm", null),
            new VoiceCatalogDto.VoicePresetDto("thu_trang", "Thu Trang", "vi", "Female", "Young", "Social media", "Nữ miền Nam · Năng động", null),
            new VoiceCatalogDto.VoicePresetDto("tuan_dung", "Tuấn Dũng", "vi", "Male", "Middle-aged", "News", "Nam miền Bắc · Tin tức", null),
            new VoiceCatalogDto.VoicePresetDto("mai_huong", "Mai Hương", "vi", "Female", "Middle-aged", "Storytelling", "Nữ miền Trung · Kể chuyện", null),
            new VoiceCatalogDto.VoicePresetDto("en_us_001", "Jessie", "en", "Female", "Young", "Social media", "English US · Clear", null),
            new VoiceCatalogDto.VoicePresetDto("en_us_006", "Joey", "en", "Male", "Young", "Narration", "English US · Warm", null)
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

        // Enrich with live upstream /v1/voice/models if an upstream Jenca Voice node is configured
        mergeUpstreamModels("minimax", minimaxModels);
        mergeUpstreamModels("elevenlabs", elevenModels);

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

        List<VoiceCatalogDto.LanguageDto> minimaxLangs = fetchLanguages("minimax");
        List<VoiceCatalogDto.LanguageDto> elevenLangs = fetchLanguages("elevenlabs");
        List<VoiceCatalogDto.VoicePresetDto> minimaxVoices = listVoices("minimax", false, 1, 50, null).getVoices();
        List<VoiceCatalogDto.VoicePresetDto> elevenVoices = listVoices("elevenlabs", false, 0, 50, null).getVoices();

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
                .voices(minimaxVoices.isEmpty() ? FREE_VOICES : minimaxVoices)
                .languages(minimaxLangs.isEmpty() ? CORE_LANGUAGES : minimaxLangs)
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
                .voices(elevenVoices.isEmpty() ? FREE_VOICES : elevenVoices)
                .languages(elevenLangs.isEmpty() ? CORE_LANGUAGES : elevenLangs)
                .build());

        return VoiceCatalogDto.builder()
                .ready(true)
                .providers(providers)
                .build();
    }

    public VoiceCatalogDto.VoiceListResponse listVoices(
            String provider,
            boolean fetchAll,
            Integer page,
            Integer pageSize,
            String search
    ) {
        String normProvider = normalizePaidOrFreeProvider(provider);
        int defaultPage = "minimax".equals(normProvider) ? 1 : 0;
        int effPage = page != null ? Math.max(defaultPage, page) : defaultPage;
        int effSize = pageSize != null ? Math.max(1, Math.min(100, pageSize)) : 50;
        String cleanSearch = search != null ? search.trim() : "";

        if ("leonix-free".equals(normProvider)) {
            List<VoiceCatalogDto.VoicePresetDto> filtered = filterBuiltinVoices(cleanSearch);
            return VoiceCatalogDto.VoiceListResponse.builder()
                    .provider("leonix-free")
                    .source("builtin")
                    .voices(filtered)
                    .hasMore(false)
                    .total(filtered.size())
                    .page(0)
                    .pageSize(effSize)
                    .build();
        }

        String cacheKey = normProvider + "|" + (fetchAll ? "1" : "0") + "|" + effPage + "|" + effSize + "|" + cleanSearch.toLowerCase(Locale.ROOT);
        CacheEntry<VoiceCatalogDto.VoiceListResponse> cached = upstreamVoicesCache.get(cacheKey);
        if (cached != null && cached.expiresAtMs() > System.currentTimeMillis()) {
            return cached.value();
        }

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
                        String gender = firstNonBlank(v, "gender");
                        String age = firstNonBlank(v, "age");
                        String category = firstNonBlank(v, "category", "use_case", "accent");
                        String preview = firstNonBlank(v, "preview_url", "previewUrl", "sample_url");
                        String tag = buildVoiceTag(v, lang, gender, category);
                        voices.add(VoiceCatalogDto.VoicePresetDto.builder()
                                .id(vid)
                                .name(vname != null ? vname : vid)
                                .language(lang != null ? lang : "")
                                .gender(gender != null ? gender : "")
                                .age(age != null ? age : "")
                                .category(category != null ? category : "")
                                .tag(tag)
                                .previewUrl(preview)
                                .build());
                    }

                    boolean hasMore = root.path("hasMore").asBoolean(false);
                    int total = root.path("total").asInt(voices.size());
                    int respPage = root.path("page").asInt(effPage);
                    int respPageSize = root.path("pageSize").asInt(effSize);
                    VoiceCatalogDto.VoiceListResponse out = VoiceCatalogDto.VoiceListResponse.builder()
                            .provider(normProvider)
                            .source("upstream")
                            .voices(voices)
                            .hasMore(hasMore)
                            .total(total)
                            .page(respPage)
                            .pageSize(respPageSize)
                            .build();
                    upstreamVoicesCache.put(cacheKey, new CacheEntry<>(out, System.currentTimeMillis() + CACHE_TTL_MS));
                    return out;
                }
            } catch (Exception ex) {
                log.warn("Failed fetching upstream /v1/voice/voices for provider {}: {}", normProvider, ex.getMessage());
            }
        }

        List<VoiceCatalogDto.VoicePresetDto> fallback = filterBuiltinVoices(cleanSearch);
        return VoiceCatalogDto.VoiceListResponse.builder()
                .provider(normProvider)
                .source("builtin")
                .voices(fallback)
                .hasMore(false)
                .total(fallback.size())
                .page(effPage)
                .pageSize(effSize)
                .build();
    }

    public List<VoiceCatalogDto.LanguageDto> fetchLanguages(String provider) {
        String normProvider = normalizePaidOrFreeProvider(provider);
        if ("leonix-free".equals(normProvider)) {
            return CORE_LANGUAGES;
        }

        CacheEntry<List<VoiceCatalogDto.LanguageDto>> cached = upstreamLanguagesCache.get(normProvider);
        if (cached != null && cached.expiresAtMs() > System.currentTimeMillis()) {
            return cached.value();
        }

        UpstreamVoiceEndpointInfo info = findVoiceUpstreamInfo(normProvider);
        if (info != null) {
            try {
                URI uri = UriComponentsBuilder.fromHttpUrl(info.baseVoiceUrl() + "/languages")
                        .queryParam("provider", normProvider)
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
                        upstreamLanguagesCache.put(normProvider, new CacheEntry<>(langs, System.currentTimeMillis() + CACHE_TTL_MS));
                        return langs;
                    }
                }
            } catch (Exception ex) {
                log.warn("Failed fetching upstream /v1/voice/languages for provider {}: {}", normProvider, ex.getMessage());
            }
        }
        return CORE_LANGUAGES;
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

        boolean hasActiveGatewayUpstream = hasActiveVoiceGateway(modelId);
        boolean isFreeProvider = provider.contains("free") || "Leonix Free".equalsIgnoreCase(modelId);

        if (hasActiveGatewayUpstream) {
            AiJobResponse job = aiJobService.createVoiceJob(user, CreateVoiceJobRequest.builder()
                    .provider(provider)
                    .model(modelId)
                    .text(cleanText)
                    .voiceId(req.getVoiceId())
                    .language(req.getLanguageCode())
                    .speed(req.getSpeed())
                    .pitch(req.getPitch())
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

    private boolean hasActiveVoiceGateway(String modelId) {
        return aiModelRepository.findById(modelId)
                .map(m -> aiCapabilityRepository.findByModelIdAndIsActiveTrue(m.getId()).stream()
                        .anyMatch(c -> "tts".equalsIgnoreCase(c.getCapabilityCode())
                                && c.getDispatchGroup() != null
                                && !aiUpstreamEndpointRepository
                                        .findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(c.getDispatchGroup().getId())
                                        .isEmpty()))
                .orElse(false);
    }

    private void mergeUpstreamModels(String provider, List<VoiceCatalogDto.ModelDto> target) {
        CacheEntry<List<VoiceCatalogDto.ModelDto>> cached = upstreamModelsCache.get(provider);
        List<VoiceCatalogDto.ModelDto> fetched;
        if (cached != null && cached.expiresAtMs() > System.currentTimeMillis()) {
            fetched = cached.value();
        } else {
            fetched = fetchUpstreamModelsForProvider(provider);
            if (!fetched.isEmpty()) {
                upstreamModelsCache.put(provider, new CacheEntry<>(fetched, System.currentTimeMillis() + CACHE_TTL_MS));
            }
        }
        Set<String> existingNormIds = new HashSet<>();
        for (VoiceCatalogDto.ModelDto dto : target) {
            existingNormIds.add(VoiceModelHelper.resolveUpstreamVoiceModelId(dto.getId(), provider).toLowerCase(Locale.ROOT));
            existingNormIds.add(dto.getId().toLowerCase(Locale.ROOT));
        }
        for (VoiceCatalogDto.ModelDto um : fetched) {
            if (!existingNormIds.contains(um.getId().toLowerCase(Locale.ROOT))) {
                target.add(um);
                existingNormIds.add(um.getId().toLowerCase(Locale.ROOT));
            }
        }
    }

    private List<VoiceCatalogDto.ModelDto> fetchUpstreamModelsForProvider(String provider) {
        UpstreamVoiceEndpointInfo info = findVoiceUpstreamInfo(provider);
        if (info == null) {
            return List.of();
        }
        try {
            URI uri = UriComponentsBuilder.fromHttpUrl(info.baseVoiceUrl() + "/models")
                    .queryParam("provider", provider)
                    .build()
                    .encode()
                    .toUri();
            JsonNode root = exchangeJsonGet(uri, info.apiKey());
            if (root == null || !root.has("models") || !root.get("models").isArray()) {
                return List.of();
            }
            List<VoiceCatalogDto.ModelDto> list = new ArrayList<>();
            for (JsonNode m : root.get("models")) {
                String id = firstNonBlank(m, "model_id", "modelId", "id");
                String name = firstNonBlank(m, "name", "display_name");
                if (id == null || id.isBlank()) {
                    continue;
                }
                list.add(VoiceCatalogDto.ModelDto.builder()
                        .id(id)
                        .name(name != null ? name : id)
                        .description("Upstream " + provider + " (" + id + ")")
                        .creditsPerChar(resolvePerCharCredits(id, provider))
                        .supportsEmotions(id.contains("v3") || "minimax".equals(provider))
                        .supportsSrt(true)
                        .build());
            }
            return list;
        } catch (Exception ex) {
            log.warn("Failed fetching upstream /v1/voice/models for provider {}: {}", provider, ex.getMessage());
            return List.of();
        }
    }

    private record UpstreamVoiceEndpointInfo(String baseVoiceUrl, String apiKey) {}

    private UpstreamVoiceEndpointInfo findVoiceUpstreamInfo(String provider) {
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
                    if (fallbackMatch == null) {
                        fallbackMatch = ep;
                    }
                }
            }
        }
        if (fallbackMatch != null) {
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

    private static List<VoiceCatalogDto.VoicePresetDto> filterBuiltinVoices(String search) {
        if (search == null || search.isBlank()) {
            return FREE_VOICES;
        }
        String q = search.toLowerCase(Locale.ROOT);
        return FREE_VOICES.stream()
                .filter(v -> v.getName().toLowerCase(Locale.ROOT).contains(q)
                        || v.getId().toLowerCase(Locale.ROOT).contains(q)
                        || v.getTag().toLowerCase(Locale.ROOT).contains(q))
                .toList();
    }

    private static String normalizePaidOrFreeProvider(String provider) {
        if (provider == null || provider.isBlank()) {
            return "leonix-free";
        }
        String lower = provider.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("minimax")) return "minimax";
        if (lower.contains("eleven")) return "elevenlabs";
        return "leonix-free";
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
        String desc = firstNonBlank(node, "description", "accent");
        if (sb.isEmpty() && desc != null) {
            sb.append(desc);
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
        List<AiModelPricing> tiers = aiModelPricingRepository.findByModelId(modelId);
        if (tiers != null && !tiers.isEmpty()) {
            AiModelPricing p = tiers.get(0);
            if ("PER_1K_CHARS".equalsIgnoreCase(p.getPriceUnit()) && p.getSellPrice() != null) {
                return p.getSellPrice().doubleValue() / 1000.0;
            }
        }
        String lower = modelId.toLowerCase(Locale.ROOT);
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
