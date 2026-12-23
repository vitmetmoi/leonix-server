package com.example.myapp.features.dubbing;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.dubbing.dto.*;
import com.example.myapp.features.gateway.*;
import com.example.myapp.features.generator.*;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.marketing.MarketingConfigService;
import com.example.myapp.features.marketing.MarketingFeatureConfig;
import com.example.myapp.features.marketing.MarketingLlmHelper;
import com.example.myapp.features.script.ScriptLlmClient;
import com.example.myapp.features.voice.VoiceService;
import com.example.myapp.features.voice.dto.VoiceQuoteRequest;
import com.example.myapp.features.voice.dto.VoiceQuoteResponse;
import com.example.myapp.features.voice.dto.VoiceSynthesizeRequest;
import com.example.myapp.features.voice.dto.VoiceSynthesizeResponse;
import com.example.myapp.features.upload.MediaOwnershipService;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class DubbingService {

    private static final Pattern SRT_TIMECODE_LINE = Pattern.compile(
            "(\\d{1,2}):(\\d{2}):(\\d{2})[,\\.](\\d{3})\\s*-->\\s*(\\d{1,2}):(\\d{2}):(\\d{2})[,\\.](\\d{3})"
    );

    private final FfmpegMediaService ffmpegMediaService;
    private final VoiceService voiceService;
    private final AiJobService aiJobService;
    private final AiJobRepository aiJobRepository;
    private final AiCapabilityRepository aiCapabilityRepository;
    private final AiUpstreamEndpointRepository aiUpstreamEndpointRepository;
    private final MarketingConfigService marketingConfigService;
    private final MarketingLlmHelper marketingLlmHelper;
    private final WalletService walletService;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final MediaOwnershipService mediaOwnershipService;

    private record SttEndpointConfig(String endpointUrl, String apiKey, String modelName, BigDecimal costPerMinute) {}

    public DubConfigDto getConfig() {
        SttEndpointConfig stt = resolveSttConfig();
        return DubConfigDto.builder()
                .ffmpegAvailable(ffmpegMediaService.isAvailable())
                .sttConfigured(stt != null)
                .sttEndpointUrl(stt != null ? stt.endpointUrl() : null)
                .sttModel(stt != null ? stt.modelName() : "whisper-1")
                .sttCostPerMinute(stt != null ? stt.costPerMinute() : BigDecimal.ZERO)
                .languages(VoiceService.CORE_LANGUAGES)
                .build();
    }

    public List<DubSourceItemDto> listUserSources(User user) {
        List<AiJob> jobs = aiJobRepository.findJobs(user.getId(), null, "COMPLETED", PageRequest.of(0, 80));
        List<DubSourceItemDto> out = new ArrayList<>();
        for (AiJob j : jobs) {
            if (j.getOutputMediaUrl() == null || j.getOutputMediaUrl().isBlank()) {
                continue;
            }
            if (!"VIDEO".equalsIgnoreCase(j.getServiceType()) && !"VOICE".equalsIgnoreCase(j.getServiceType())) {
                continue;
            }
            out.add(DubSourceItemDto.builder()
                    .id(j.getId())
                    .jobUuid(j.getJobUuid())
                    .title(buildJobDisplayTitle(j))
                    .serviceType(j.getServiceType())
                    .model(j.getModel() != null ? j.getModel().getName() : "Studio Media")
                    .mediaUrl(j.getOutputMediaUrl())
                    .createdAt(j.getCreatedAt())
                    .build());
        }
        return out;
    }

    public Map<String, Object> quoteTranscribe(User user, double durationSeconds) {
        SttEndpointConfig stt = resolveSttConfig();
        BigDecimal perMin = stt != null ? stt.costPerMinute() : BigDecimal.ZERO;
        BigDecimal cost = calculateSttCost(durationSeconds, perMin);
        BigDecimal balance = user != null ? walletService.getOrCreateWallet(user).getAvailable() : null;
        return Map.of(
                "durationSeconds", Math.max(0.0, durationSeconds),
                "costCredits", cost,
                "sttConfigured", stt != null,
                "availableBalance", balance != null ? balance : BigDecimal.ZERO
        );
    }

    public DubTranscribeResponse transcribe(User user, DubTranscribeRequest req) {
        if (req.getSrtContent() != null && !req.getSrtContent().isBlank()) {
            List<DubSegmentDto> parsed = parseSrtSegments(req.getSrtContent());
            if (parsed.isEmpty()) {
                throw new IllegalArgumentException("Nội dung SRT không hợp lệ hoặc chưa có câu thoại.");
            }
            double probedDuration = req.getDurationSeconds() != null && req.getDurationSeconds() > 0
                    ? req.getDurationSeconds()
                    : parsed.get(parsed.size() - 1).getEndSec();
            int width = 0;
            int height = 0;
            boolean hasAudio = true;
            if (req.getMediaUrl() != null && !req.getMediaUrl().isBlank()) {
                try {
                    FfmpegMediaService.VideoStreamInfo info = ffmpegMediaService.probeMediaUrl(req.getMediaUrl());
                    if (info.durationSeconds() > 0) probedDuration = info.durationSeconds();
                    width = info.width();
                    height = info.height();
                    hasAudio = info.hasAudio();
                } catch (Exception ignored) {
                }
            }
            BigDecimal balance = user != null ? walletService.getOrCreateWallet(user).getAvailable() : BigDecimal.ZERO;
            return DubTranscribeResponse.builder()
                    .source("srt")
                    .detectedLanguage(req.getSourceLanguage() != null ? req.getSourceLanguage() : "auto")
                    .durationSeconds(probedDuration)
                    .width(width)
                    .height(height)
                    .hasAudio(hasAudio)
                    .costCredits(BigDecimal.ZERO)
                    .availableBalance(balance)
                    .srtContent(buildSrtFromSegments(parsed, false))
                    .segments(parsed)
                    .build();
        }

        if (req.getMediaUrl() == null || req.getMediaUrl().isBlank()) {
            throw new IllegalArgumentException("Vui lòng chọn hoặc tải lên audio/video trước khi nhận dạng.");
        }

        FfmpegMediaService.VideoStreamInfo streamInfo;
        try {
            streamInfo = ffmpegMediaService.probeMediaUrl(req.getMediaUrl());
        } catch (Exception ex) {
            throw new IllegalArgumentException("Không đọc được tệp media nguồn: " + ex.getMessage());
        }

        SttEndpointConfig stt = resolveSttConfig();
        if (stt == null) {
            throw new IllegalStateException(
                    "Chưa cấu hình node STT (Whisper) trong Admin > AI Gateway hoặc Cấu hình. Bạn có thể dán / tải file .SRT ngay bên dưới để lồng tiếng miễn phí."
            );
        }

        double durationSec = streamInfo.durationSeconds() > 0
                ? streamInfo.durationSeconds()
                : (req.getDurationSeconds() != null ? req.getDurationSeconds() : 10.0);
        BigDecimal cost = calculateSttCost(durationSec, stt.costPerMinute());
        String jobUuid = "stt_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        boolean charge = cost.signum() > 0;
        if (charge) {
            walletService.reserveCredits(user, cost, jobUuid);
        }

        Path wavPath = null;
        try {
            wavPath = ffmpegMediaService.extractAudioWavForStt(req.getMediaUrl());
            DubTranscribeResponse upstreamParsed = callWhisperEndpoint(stt, wavPath, req.getSourceLanguage(), streamInfo);
            if (charge) {
                walletService.settleCredits(user, cost, jobUuid);
            }
            BigDecimal bal = walletService.getOrCreateWallet(user).getAvailable();
            upstreamParsed.setCostCredits(cost);
            upstreamParsed.setAvailableBalance(bal);
            upstreamParsed.setSrtContent(buildSrtFromSegments(upstreamParsed.getSegments(), false));
            return upstreamParsed;
        } catch (RuntimeException ex) {
            if (charge) {
                try {
                    walletService.refundCredits(user, cost, jobUuid);
                } catch (Exception ignored) {
                }
            }
            throw ex;
        } catch (Exception ex) {
            if (charge) {
                try {
                    walletService.refundCredits(user, cost, jobUuid);
                } catch (Exception ignored) {
                }
            }
            throw new IllegalStateException("Nhận dạng giọng nói thất bại: " + ex.getMessage());
        } finally {
            if (wavPath != null) {
                try {
                    Files.deleteIfExists(wavPath);
                } catch (Exception ignored) {
                }
            }
        }
    }

    public DubTranslateResponse translate(User user, DubTranslateRequest req) {
        List<DubSegmentDto> input = req.getSegments() != null ? req.getSegments() : List.of();
        if (input.isEmpty() || input.size() > 500) {
            throw new IllegalArgumentException("Số phân đoạn phải nằm trong khoảng 1 đến 500.");
        }
        int charCount = input.stream().map(DubSegmentDto::getSourceText).filter(Objects::nonNull).mapToInt(String::length).sum();
        if (charCount > 200_000) {
            throw new IllegalArgumentException("Nội dung dịch vượt quá giới hạn 200.000 ký tự.");
        }
        BigDecimal cost = BigDecimal.valueOf(Math.max(1, (charCount + 999) / 1000));
        String jobUuid = "dub_translate_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        walletService.reserveCredits(user, cost, jobUuid);
        try {
            DubTranslateResponse response = translateInternal(req);
            walletService.settleCredits(user, cost, jobUuid);
            return response;
        } catch (RuntimeException ex) {
            walletService.refundCredits(user, cost, jobUuid);
            throw ex;
        }
    }

    private DubTranslateResponse translateInternal(DubTranslateRequest req) {
        List<DubSegmentDto> input = req.getSegments() != null ? req.getSegments() : List.of();
        if (input.isEmpty()) {
            throw new IllegalArgumentException("Chưa có phân đoạn phụ đề nào để dịch hoặc hiệu chỉnh.");
        }
        String engine = req.getEngine() != null ? req.getEngine().trim().toUpperCase(Locale.ROOT) : "GOOGLE";
        String targetLang = (req.getTargetLanguage() != null && !req.getTargetLanguage().isBlank())
                ? req.getTargetLanguage().trim() : "vi";
        String sourceLang = (req.getSourceLanguage() != null && !req.getSourceLanguage().isBlank())
                ? req.getSourceLanguage().trim() : "auto";

        List<DubSegmentDto> working = new ArrayList<>(input.size());
        for (int i = 0; i < input.size(); i++) {
            DubSegmentDto src = input.get(i);
            working.add(DubSegmentDto.builder()
                    .index(i + 1)
                    .startSec(src.getStartSec())
                    .endSec(Math.max(src.getStartSec() + 0.2, src.getEndSec()))
                    .sourceText(src.getSourceText() != null ? src.getSourceText().trim() : "")
                    .translatedText(src.getTranslatedText() != null ? src.getTranslatedText().trim() : "")
                    .build());
        }

        if ("REWRITE".equals(engine)) {
            rewriteSegmentsForTiming(working, targetLang);
            return DubTranslateResponse.builder().engineUsed("LLM_REWRITE").segments(working).build();
        }

        if ("GOOGLE".equals(engine)) {
            boolean allGoogleOk = translateViaGoogleBatch(working, sourceLang, targetLang);
            if (!allGoogleOk) {
                translateViaLlmBatch(working, targetLang, Boolean.TRUE.equals(req.getAutoRewrite()));
                return DubTranslateResponse.builder().engineUsed("LLM_FALLBACK").segments(working).build();
            }
            if (Boolean.TRUE.equals(req.getAutoRewrite())) {
                try {
                    rewriteSegmentsForTiming(working, targetLang);
                } catch (Exception ex) {
                    log.debug("Optional auto-rewrite skipped: {}", ex.getMessage());
                }
            }
            return DubTranslateResponse.builder().engineUsed("GOOGLE").segments(working).build();
        }

        translateViaLlmBatch(working, targetLang, Boolean.TRUE.equals(req.getAutoRewrite()));
        return DubTranslateResponse.builder().engineUsed("LLM").segments(working).build();
    }

    public VoiceQuoteResponse quoteRender(User user, DubRenderRequest req) {
        String mode = normalizeMode(req.getMode());
        if ("SUBTITLE_ONLY".equals(mode)) {
            BigDecimal bal = user != null ? walletService.getOrCreateWallet(user).getAvailable() : null;
            return VoiceQuoteResponse.builder()
                    .provider("subtitle")
                    .modelId("subtitle-only")
                    .totalCharacters(0)
                    .totalCredits(BigDecimal.ZERO)
                    .includesCaptionsSurcharge(false)
                    .availableBalance(bal)
                    .segmentCredits(List.of())
                    .build();
        }
        List<String> texts;
        if ("VOICEOVER".equals(mode)) {
            String vo = req.getVoiceoverText() != null ? req.getVoiceoverText().trim() : "";
            texts = vo.isEmpty() ? List.of() : List.of(vo);
        } else {
            List<DubSegmentDto> segs = req.getSegments() != null ? req.getSegments() : List.of();
            texts = segs.stream()
                    .map(s -> firstNonBlankStr(s.getTranslatedText(), s.getSourceText()))
                    .filter(s -> s != null && !s.isBlank())
                    .toList();
        }
        return voiceService.calculateQuote(user, VoiceQuoteRequest.builder()
                .provider(req.getProvider() != null ? req.getProvider() : "leonix-free")
                .modelId(req.getModelId())
                .exportSrt(Boolean.TRUE.equals(req.getExportSrt()))
                .segments(texts)
                .build());
    }

    public DubRenderResponse render(User user, DubRenderRequest req) {
        if (req.getMediaUrl() == null || req.getMediaUrl().isBlank()) {
            throw new IllegalArgumentException("Thiếu video/audio nguồn để lồng tiếng.");
        }
        mediaOwnershipService.requireReadable(user, req.getMediaUrl());
        String mode = normalizeMode(req.getMode());
        List<DubSegmentDto> segments = req.getSegments() != null ? req.getSegments() : List.of();
        if (segments.size() > 32) {
            throw new IllegalArgumentException("Tối đa 32 đoạn thoại cho mỗi lần dựng.");
        }
        double totalSegmentDuration = segments.stream()
                .filter(Objects::nonNull)
                .mapToDouble(s -> Math.max(0.3, s.getEndSec() - s.getStartSec()))
                .sum();
        if (totalSegmentDuration > 600.0) {
            throw new IllegalArgumentException("Tổng thời lượng đoạn thoại vượt quá 600 giây.");
        }
        boolean exportSrt = Boolean.TRUE.equals(req.getExportSrt());
        String lang = (req.getTargetLanguage() != null && !req.getTargetLanguage().isBlank())
                ? req.getTargetLanguage().trim() : "vi";

        List<FfmpegMediaService.DubAudioSegment> renderAudioSegments = new ArrayList<>();
        BigDecimal totalCost = BigDecimal.ZERO;

        if ("DUB".equals(mode)) {
            List<DubSegmentDto> validSegs = segments.stream()
                    .filter(s -> firstNonBlankStr(s.getTranslatedText(), s.getSourceText()) != null)
                    .toList();
            if (validSegs.isEmpty()) {
                throw new IllegalArgumentException("Chưa có câu thoại dịch nào để lồng tiếng.");
            }
            for (DubSegmentDto seg : validSegs) {
                String spoken = firstNonBlankStr(seg.getTranslatedText(), seg.getSourceText());
                VoiceSynthesizeResponse synth = voiceService.synthesize(user, VoiceSynthesizeRequest.builder()
                        .provider(req.getProvider() != null ? req.getProvider() : "leonix-free")
                        .modelId(req.getModelId())
                        .voiceId(req.getVoiceId())
                        .languageCode(lang)
                        .text(spoken)
                        .speed(req.getSpeed())
                        .pitch(req.getPitch())
                        .emotion(req.getEmotion())
                        .exportSrt(exportSrt)
                        .build());
                if (synth.getCostCredits() != null) {
                    totalCost = totalCost.add(synth.getCostCredits());
                }
                renderAudioSegments.add(new FfmpegMediaService.DubAudioSegment(
                        synth.getAudioUrl(),
                        seg.getStartSec(),
                        Math.max(seg.getStartSec() + 0.3, seg.getEndSec()),
                        spoken
                ));
            }
        } else if ("VOICEOVER".equals(mode)) {
            String voText = req.getVoiceoverText() != null ? req.getVoiceoverText().trim() : "";
            if (voText.isEmpty()) {
                throw new IllegalArgumentException("Vui lòng nhập lời thoại cần chèn vào video.");
            }
            VoiceSynthesizeResponse synth = voiceService.synthesize(user, VoiceSynthesizeRequest.builder()
                    .provider(req.getProvider() != null ? req.getProvider() : "leonix-free")
                    .modelId(req.getModelId())
                    .voiceId(req.getVoiceId())
                    .languageCode(lang)
                    .text(voText)
                    .speed(req.getSpeed())
                    .pitch(req.getPitch())
                    .emotion(req.getEmotion())
                    .exportSrt(exportSrt)
                    .build());
            if (synth.getCostCredits() != null) {
                totalCost = totalCost.add(synth.getCostCredits());
            }
            double dur = Math.max(1.0, synth.getDurationSeconds());
            renderAudioSegments.add(new FfmpegMediaService.DubAudioSegment(synth.getAudioUrl(), 0.0, dur, voText));
        } else {
            // SUBTITLE_ONLY
            for (DubSegmentDto seg : segments) {
                String text = firstNonBlankStr(seg.getTranslatedText(), seg.getSourceText());
                if (text != null) {
                    renderAudioSegments.add(new FfmpegMediaService.DubAudioSegment(
                            null, seg.getStartSec(), Math.max(seg.getStartSec() + 0.3, seg.getEndSec()), text
                    ));
                }
            }
            if (renderAudioSegments.isEmpty()) {
                throw new IllegalArgumentException("Chưa có phụ đề nào để chèn vào video.");
            }
        }

        String finalSrt = buildSrtFromRenderSegments(renderAudioSegments);
        FfmpegMediaService.DubRenderSpec spec = new FfmpegMediaService.DubRenderSpec(
                req.getMediaUrl(),
                mode,
                renderAudioSegments,
                Boolean.TRUE.equals(req.getMuteOriginalAudio()),
                Boolean.TRUE.equals(req.getRemoveVocals()),
                req.getOriginalVolume() != null ? req.getOriginalVolume() : 0.25,
                req.getVoiceVolume() != null ? req.getVoiceVolume() : 1.0,
                req.getMusicUrl(),
                req.getTrackId(),
                req.getBgmVolume() != null ? req.getBgmVolume() : 0.20,
                Boolean.TRUE.equals(req.getBurnSubtitles()),
                req.getAspectRatio(),
                req.getResolution(),
                Boolean.TRUE.equals(req.getKaraokeHighlight()),
                req.getFontName(),
                req.getFontSizePct() != null ? req.getFontSizePct() : 100,
                req.getTextColorHex(),
                req.getHighlightColorHex(),
                req.getOutlineColorHex(),
                req.getOutlineThickness() != null ? req.getOutlineThickness() : 47,
                Boolean.TRUE.equals(req.getRoundedBox()),
                Boolean.TRUE.equals(req.getUppercase()),
                req.getPositionPct() != null ? req.getPositionPct() : 84,
                req.getTitle()
        );

        FfmpegMediaService.MixOutcome out = ffmpegMediaService.renderDubbedVideo(spec);
        if (!out.success()) {
            throw new IllegalStateException(out.errorMessage());
        }

        double outDuration = 10.0;
        try {
            outDuration = ffmpegMediaService.probeMediaUrl(out.outputUrl()).durationSeconds();
        } catch (Exception ignored) {
        }

        String promptLabel = req.getTitle() != null && !req.getTitle().isBlank()
                ? req.getTitle().trim()
                : ("Dubbing (" + mode + " → " + lang + ")");
        AiJobResponse recorded = aiJobService.recordCompletedLocalJob(
                user,
                "VIDEO",
                mode.toLowerCase(Locale.ROOT),
                req.getModelId(),
                req.getProvider(),
                promptLabel,
                out.outputUrl(),
                finalSrt,
                totalCost
        );

        BigDecimal bal = walletService.getOrCreateWallet(user).getAvailable();
        return DubRenderResponse.builder()
                .jobUuid(recorded != null ? recorded.getJobUuid() : null)
                .videoUrl(out.outputUrl())
                .srtContent(finalSrt)
                .durationSeconds(outDuration)
                .totalCostCredits(totalCost)
                .availableBalance(bal)
                .segmentCount(renderAudioSegments.size())
                .build();
    }

    private DubTranscribeResponse callWhisperEndpoint(
            SttEndpointConfig stt,
            Path wavPath,
            String sourceLanguage,
            FfmpegMediaService.VideoStreamInfo streamInfo
    ) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON, MediaType.TEXT_PLAIN));
        if (stt.apiKey() != null && !stt.apiKey().isBlank()) {
            headers.setBearerAuth(stt.apiKey());
        }

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new FileSystemResource(wavPath));
        body.add("model", stt.modelName());
        body.add("response_format", "verbose_json");
        if (sourceLanguage != null && !sourceLanguage.isBlank() && !"auto".equalsIgnoreCase(sourceLanguage)) {
            body.add("language", sourceLanguage.trim());
        }

        ResponseEntity<String> res = restTemplate.exchange(
                URI.create(stt.endpointUrl()),
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                String.class
        );
        String raw = res.getBody() != null ? res.getBody().trim() : "";
        if (raw.isEmpty()) {
            throw new IllegalStateException("STT upstream không trả dữ liệu.");
        }

        List<DubSegmentDto> segments = new ArrayList<>();
        String detected = sourceLanguage != null ? sourceLanguage : "auto";
        if (raw.startsWith("{")) {
            JsonNode root = objectMapper.readTree(raw);
            if (root.has("language") && root.get("language").isTextual()) {
                detected = root.get("language").asText();
            }
            if (root.has("segments") && root.get("segments").isArray()) {
                int idx = 1;
                for (JsonNode s : root.get("segments")) {
                    String text = s.path("text").asText("").trim();
                    if (text.isEmpty()) continue;
                    segments.add(DubSegmentDto.builder()
                            .index(idx++)
                            .startSec(s.path("start").asDouble(0.0))
                            .endSec(Math.max(s.path("start").asDouble(0.0) + 0.3, s.path("end").asDouble(1.0)))
                            .sourceText(text)
                            .translatedText("")
                            .build());
                }
            } else if (root.has("text") && root.get("text").isTextual()) {
                String text = root.get("text").asText("").trim();
                if (!text.isEmpty()) {
                    segments.add(DubSegmentDto.builder()
                            .index(1).startSec(0.0).endSec(Math.max(1.0, streamInfo.durationSeconds()))
                            .sourceText(text).translatedText("").build());
                }
            }
        } else {
            segments.addAll(parseSrtSegments(raw));
        }

        if (segments.isEmpty()) {
            throw new IllegalStateException("Không nhận dạng được lời thoại từ tệp media.");
        }

        return DubTranscribeResponse.builder()
                .source("whisper")
                .detectedLanguage(detected)
                .durationSeconds(streamInfo.durationSeconds())
                .width(streamInfo.width())
                .height(streamInfo.height())
                .hasAudio(streamInfo.hasAudio())
                .segments(segments)
                .build();
    }

    private boolean translateViaGoogleBatch(List<DubSegmentDto> segments, String sourceLang, String targetLang) {
        String sl = (sourceLang == null || sourceLang.isBlank() || "auto".equalsIgnoreCase(sourceLang)) ? "auto" : sourceLang;
        try {
            for (DubSegmentDto seg : segments) {
                if (seg.getSourceText().isBlank()) continue;
                URI uri = UriComponentsBuilder.fromHttpUrl("https://translate.googleapis.com/translate_a/single")
                        .queryParam("client", "gtx")
                        .queryParam("sl", sl)
                        .queryParam("tl", targetLang)
                        .queryParam("dt", "t")
                        .queryParam("q", seg.getSourceText())
                        .build()
                        .encode()
                        .toUri();
                ResponseEntity<String> res = restTemplate.getForEntity(uri, String.class);
                JsonNode root = objectMapper.readTree(res.getBody());
                StringBuilder out = new StringBuilder();
                if (root.isArray() && root.size() > 0 && root.get(0).isArray()) {
                    for (JsonNode part : root.get(0)) {
                        if (part.isArray() && part.size() > 0 && part.get(0).isTextual()) {
                            out.append(part.get(0).asText());
                        }
                    }
                }
                String translated = out.toString().trim();
                if (translated.isEmpty()) {
                    return false;
                }
                seg.setTranslatedText(translated);
            }
            return true;
        } catch (Exception ex) {
            log.warn("Google GTX translate fallback triggered: {}", ex.getMessage());
            return false;
        }
    }

    private void translateViaLlmBatch(List<DubSegmentDto> segments, String targetLang, boolean fitDuration) {
        StringBuilder linesPayload = new StringBuilder();
        for (DubSegmentDto s : segments) {
            linesPayload.append(String.format(Locale.US, "[%d] (%.1fs): %s\n",
                    s.getIndex(), Math.max(0.5, s.getEndSec() - s.getStartSec()), s.getSourceText()));
        }
        String timingRule = fitDuration
                ? "Dịch tự nhiên, ngắn gọn để khi đọc TTS vừa với thời lượng (giây) ghi trong ngoặc."
                : "Dịch chính xác, tự nhiên theo ngữ cảnh nói.";
        String sys = """
                Bạn là biên dịch viên lồng tiếng video chuyên nghiệp sang ngôn ngữ mã '%s'.
                %s
                Trả về DUY NHẤT JSON: { "translations": ["câu dịch đoạn 1", "câu dịch đoạn 2", ...] }
                Phải trả đúng %d phần tử theo thứ tự.
                """.formatted(targetLang, timingRule, segments.size());

        ScriptLlmClient.RawCompletionResult raw = marketingLlmHelper.complete(
                sys, linesPayload.toString(), linesPayload.toString(), targetLang, 4096);
        JsonNode root = marketingLlmHelper.parseJsonResult(raw.text());
        JsonNode arr = root != null ? root.path("translations") : null;
        if (arr == null || !arr.isArray()) {
            throw new IllegalStateException("LLM không trả về danh sách bản dịch hợp lệ.");
        }
        for (int i = 0; i < segments.size() && i < arr.size(); i++) {
            String t = arr.get(i).asText("").trim();
            if (!t.isEmpty()) {
                segments.get(i).setTranslatedText(t);
            }
        }
    }

    private void rewriteSegmentsForTiming(List<DubSegmentDto> segments, String targetLang) {
        StringBuilder linesPayload = new StringBuilder();
        for (DubSegmentDto s : segments) {
            String candidate = firstNonBlankStr(s.getTranslatedText(), s.getSourceText());
            linesPayload.append(String.format(Locale.US, "[%d] (%.1fs): %s\n",
                    s.getIndex(), Math.max(0.5, s.getEndSec() - s.getStartSec()), candidate != null ? candidate : ""));
        }
        String sys = """
                Bạn là đạo diễn lồng tiếng cho ngôn ngữ '%s'. Hãy viết lại mỗi câu ngắn gọn, tự nhiên như văn nói để đọc TTS khớp vừa khung thời gian ghi trong ngoặc mà không mất ý chính.
                Trả về DUY NHẤT JSON: { "translations": ["câu chỉnh 1", "câu chỉnh 2", ...] }
                Phải trả đúng %d phần tử theo thứ tự.
                """.formatted(targetLang, segments.size());

        ScriptLlmClient.RawCompletionResult raw = marketingLlmHelper.complete(
                sys, linesPayload.toString(), linesPayload.toString(), targetLang, 4096);
        JsonNode root = marketingLlmHelper.parseJsonResult(raw.text());
        JsonNode arr = root != null ? root.path("translations") : null;
        if (arr == null || !arr.isArray()) {
            throw new IllegalStateException("LLM hiệu chỉnh không trả về kết quả hợp lệ.");
        }
        for (int i = 0; i < segments.size() && i < arr.size(); i++) {
            String t = arr.get(i).asText("").trim();
            if (!t.isEmpty()) {
                segments.get(i).setTranslatedText(t);
            }
        }
    }

    private SttEndpointConfig resolveSttConfig() {
        List<AiCapability> sttCaps = aiCapabilityRepository.findByCapabilityCodeIgnoreCaseAndIsActiveTrue("stt");
        if (sttCaps != null) {
            for (AiCapability cap : sttCaps) {
                if (cap.getDispatchGroup() == null) continue;
                List<AiUpstreamEndpoint> eps = aiUpstreamEndpointRepository
                        .findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(cap.getDispatchGroup().getId());
                for (AiUpstreamEndpoint ep : eps) {
                    if (ep.getEndpointUrl() != null && !ep.getEndpointUrl().isBlank()) {
                        String model = cap.getModel() != null ? cap.getModel().getId() : "whisper-1";
                        return new SttEndpointConfig(ep.getEndpointUrl().trim(), ep.getApiKeyEncrypted(), model, BigDecimal.ZERO);
                    }
                }
            }
        }
        MarketingFeatureConfig cfg = marketingConfigService != null ? marketingConfigService.getOrCreateConfig() : null;
        if (cfg != null && cfg.getSttEndpointUrl() != null && !cfg.getSttEndpointUrl().isBlank()) {
            return new SttEndpointConfig(
                    cfg.getSttEndpointUrl().trim(),
                    cfg.getSttApiKeyEncrypted(),
                    cfg.getSttModel() != null && !cfg.getSttModel().isBlank() ? cfg.getSttModel().trim() : "whisper-1",
                    cfg.getSttCostPerMinute() != null ? cfg.getSttCostPerMinute() : BigDecimal.ZERO
            );
        }
        return null;
    }

    static BigDecimal calculateSttCost(double durationSeconds, BigDecimal costPerMinute) {
        if (costPerMinute == null || costPerMinute.signum() <= 0 || durationSeconds <= 0) {
            return BigDecimal.ZERO;
        }
        long mins = Math.max(1L, (long) Math.ceil(durationSeconds / 60.0));
        return costPerMinute.multiply(BigDecimal.valueOf(mins)).setScale(2, RoundingMode.HALF_UP);
    }

    public static List<DubSegmentDto> parseSrtSegments(String rawSrt) {
        if (rawSrt == null || rawSrt.isBlank()) {
            return List.of();
        }
        String normalized = rawSrt.replace("\uFEFF", "").replace("\r\n", "\n").trim();
        String[] blocks = normalized.split("\n{2,}");
        List<DubSegmentDto> list = new ArrayList<>();
        int idx = 1;
        for (String block : blocks) {
            String[] lines = block.trim().split("\n");
            if (lines.length < 2) continue;
            int timeLineIdx = -1;
            Matcher m = null;
            for (int i = 0; i < Math.min(2, lines.length); i++) {
                Matcher candidate = SRT_TIMECODE_LINE.matcher(lines[i].trim());
                if (candidate.find()) {
                    timeLineIdx = i;
                    m = candidate;
                    break;
                }
            }
            if (timeLineIdx < 0 || m == null) continue;
            double start = hmsToSec(m.group(1), m.group(2), m.group(3), m.group(4));
            double end = hmsToSec(m.group(5), m.group(6), m.group(7), m.group(8));
            StringBuilder textSb = new StringBuilder();
            for (int i = timeLineIdx + 1; i < lines.length; i++) {
                String t = lines[i].trim();
                if (!t.isEmpty()) {
                    if (!textSb.isEmpty()) textSb.append(' ');
                    textSb.append(t);
                }
            }
            if (!textSb.isEmpty()) {
                list.add(DubSegmentDto.builder()
                        .index(idx++)
                        .startSec(start)
                        .endSec(Math.max(start + 0.25, end))
                        .sourceText(textSb.toString())
                        .translatedText("")
                        .build());
            }
        }
        return list;
    }

    private static String buildSrtFromSegments(List<DubSegmentDto> segments, boolean preferTranslated) {
        StringBuilder sb = new StringBuilder();
        int idx = 1;
        for (DubSegmentDto seg : segments) {
            String line = preferTranslated
                    ? firstNonBlankStr(seg.getTranslatedText(), seg.getSourceText())
                    : firstNonBlankStr(seg.getSourceText(), seg.getTranslatedText());
            if (line == null) continue;
            sb.append(idx++).append('\n')
                    .append(VoiceService.formatSrtTime(seg.getStartSec())).append(" --> ")
                    .append(VoiceService.formatSrtTime(seg.getEndSec())).append('\n')
                    .append(line).append("\n\n");
        }
        return sb.toString().trim();
    }

    private static String buildSrtFromRenderSegments(List<FfmpegMediaService.DubAudioSegment> segments) {
        StringBuilder sb = new StringBuilder();
        int idx = 1;
        for (FfmpegMediaService.DubAudioSegment seg : segments) {
            if (seg.text() == null || seg.text().isBlank()) continue;
            sb.append(idx++).append('\n')
                    .append(VoiceService.formatSrtTime(seg.startSec())).append(" --> ")
                    .append(VoiceService.formatSrtTime(seg.endSec())).append('\n')
                    .append(seg.text().trim()).append("\n\n");
        }
        return sb.toString().trim();
    }

    private static double hmsToSec(String h, String m, String s, String ms) {
        return Integer.parseInt(h) * 3600.0
                + Integer.parseInt(m) * 60.0
                + Integer.parseInt(s)
                + Integer.parseInt(ms) / 1000.0;
    }

    private static String normalizeMode(String raw) {
        if (raw == null || raw.isBlank()) return "DUB";
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if ("VOICEOVER".equals(upper) || "SUBTITLE_ONLY".equals(upper)) return upper;
        return "DUB";
    }

    private static String firstNonBlankStr(String a, String b) {
        if (a != null && !a.isBlank()) return a.trim();
        if (b != null && !b.isBlank()) return b.trim();
        return null;
    }

    private static String buildJobDisplayTitle(AiJob j) {
        String base = j.getModel() != null ? j.getModel().getName() : j.getServiceType();
        if (j.getPrompt() != null && !j.getPrompt().isBlank()) {
            String p = j.getPrompt().trim().replaceAll("\\s+", " ");
            if (p.length() > 48) p = p.substring(0, 45) + "...";
            return "#" + j.getId() + " · " + p;
        }
        return "#" + j.getId() + " · " + base;
    }
}
