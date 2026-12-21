package com.example.myapp.features.sales;

import com.example.myapp.exception.PublicErrorMessages;
import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.gateway.AiGatewayService;
import com.example.myapp.features.gateway.AiModel;
import com.example.myapp.features.gateway.AiModelRepository;
import com.example.myapp.features.generator.AiJob;
import com.example.myapp.features.generator.AiJobRepository;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.generator.dto.CreateImageJobRequest;
import com.example.myapp.features.generator.dto.CreateVideoJobRequest;
import com.example.myapp.features.generator.dto.CreateVoiceJobRequest;
import com.example.myapp.features.marketing.MarketingConfigService;
import com.example.myapp.features.marketing.MarketingFeatureConfig;
import com.example.myapp.features.marketing.MarketingLlmHelper;
import com.example.myapp.features.sales.dto.*;
import com.example.myapp.features.script.ScriptConfig;
import com.example.myapp.features.script.ScriptConfigRepository;
import com.example.myapp.features.script.ScriptLlmClient;
import com.example.myapp.features.wallet.WalletService;
import com.example.myapp.features.wallet.dto.WalletResponse;
import com.example.myapp.features.workspace.Project;
import com.example.myapp.features.workspace.ProjectRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Orchestrates Video Bán Hàng AI drafts, product analysis, 3-concept synthesis,
 * 6-step production pipeline (Concept -> Duyệt cảnh -> Storyboard -> Render -> QA -> Xong),
 * TVC consistency, TTS/BGM mixing, and final MP4 export.
 */
@Service
@Slf4j
public class SalesServiceImpl implements SalesService {

    private final SalesEditorDraftRepository draftRepository;
    private final SalesStoryboardRepository storyboardRepository;
    private final AiModelRepository aiModelRepository;
    private final AiGatewayService aiGatewayService;
    private final AiJobService aiJobService;
    private final AiJobRepository aiJobRepository;
    private final ScriptConfigRepository scriptConfigRepository;
    private final ScriptLlmClient scriptLlmClient;
    private final WalletService walletService;
    private final ProjectRepository projectRepository;
    private final FfmpegMediaService ffmpegMediaService;
    private final MarketingConfigService marketingConfigService;
    private final MarketingLlmHelper marketingLlmHelper;

    public SalesServiceImpl(
            SalesEditorDraftRepository draftRepository,
            SalesStoryboardRepository storyboardRepository,
            AiModelRepository aiModelRepository,
            AiGatewayService aiGatewayService,
            AiJobService aiJobService,
            AiJobRepository aiJobRepository,
            ScriptConfigRepository scriptConfigRepository,
            ScriptLlmClient scriptLlmClient,
            WalletService walletService,
            ProjectRepository projectRepository,
            FfmpegMediaService ffmpegMediaService
    ) {
        this(
                draftRepository,
                storyboardRepository,
                aiModelRepository,
                aiGatewayService,
                aiJobService,
                aiJobRepository,
                scriptConfigRepository,
                scriptLlmClient,
                walletService,
                projectRepository,
                ffmpegMediaService,
                null,
                null
        );
    }

    @Autowired
    public SalesServiceImpl(
            SalesEditorDraftRepository draftRepository,
            SalesStoryboardRepository storyboardRepository,
            AiModelRepository aiModelRepository,
            AiGatewayService aiGatewayService,
            AiJobService aiJobService,
            AiJobRepository aiJobRepository,
            ScriptConfigRepository scriptConfigRepository,
            ScriptLlmClient scriptLlmClient,
            WalletService walletService,
            ProjectRepository projectRepository,
            FfmpegMediaService ffmpegMediaService,
            MarketingConfigService marketingConfigService,
            MarketingLlmHelper marketingLlmHelper
    ) {
        this.draftRepository = draftRepository;
        this.storyboardRepository = storyboardRepository;
        this.aiModelRepository = aiModelRepository;
        this.aiGatewayService = aiGatewayService;
        this.aiJobService = aiJobService;
        this.aiJobRepository = aiJobRepository;
        this.scriptConfigRepository = scriptConfigRepository;
        this.scriptLlmClient = scriptLlmClient;
        this.walletService = walletService;
        this.projectRepository = projectRepository;
        this.ffmpegMediaService = ffmpegMediaService;
        this.marketingConfigService = marketingConfigService;
        this.marketingLlmHelper = marketingLlmHelper;
    }

    private MarketingFeatureConfig ensureSalesActive() {
        if (marketingConfigService == null) {
            return null;
        }
        MarketingFeatureConfig cfg = marketingConfigService.getOrCreateConfig();
        if (cfg != null && Boolean.FALSE.equals(cfg.getSalesIsActive())) {
            throw new IllegalArgumentException("Tính năng Video Bán Hàng AI hiện đang tạm bảo trì bởi Quản trị viên.");
        }
        return cfg;
    }

    private final Set<String> inFlightMixKeys = ConcurrentHashMap.newKeySet();

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> VALID_STEPS = Set.of("concept", "scenes", "storyboard", "render", "qa", "done");

    private static final Pattern OG_TITLE_PATTERN = Pattern.compile(
            "<meta[^>]+property=[\"']og:title[\"'][^>]+content=[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern HTML_TITLE_PATTERN = Pattern.compile(
            "<title[^>]*>([^<]+)</title>",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern OG_IMAGE_PATTERN = Pattern.compile(
            "<meta[^>]+property=[\"']og:image[\"'][^>]+content=[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE
    );

    @Override
    @Transactional(readOnly = true)
    public SalesDraftDto getDraft(User user) {
        return draftRepository.findByUserId(user.getId())
                .map(draft -> readJsonOrDefault(draft.getDraftJson(), SalesDraftDto.class, defaultDraft()))
                .orElseGet(this::defaultDraft);
    }

    @Override
    @Transactional
    public SalesDraftDto saveDraft(User user, SalesDraftDto draftDto) {
        SalesDraftDto normalized = draftDto != null ? draftDto : defaultDraft();
        String serialized = writeJson(normalized, "{}");
        SalesEditorDraft entity = draftRepository.findByUserId(user.getId())
                .orElseGet(() -> SalesEditorDraft.builder().user(user).draftJson("{}").build());
        entity.setDraftJson(serialized);
        draftRepository.save(entity);
        return normalized;
    }

    @Override
    public SalesAnalyzeProductResponse analyzeProductUrl(SalesAnalyzeProductRequest request) {
        String raw = request.getUrlOrText() != null ? request.getUrlOrText().trim() : "";
        String lower = raw.toLowerCase(Locale.ROOT);
        String platform = detectPlatform(lower);
        boolean looksLikeUrl = lower.startsWith("http://") || lower.startsWith("https://");

        if (!looksLikeUrl) {
            return SalesAnalyzeProductResponse.builder()
                    .platform("Manual")
                    .productName(raw)
                    .normalizedUrl(null)
                    .extractedImages(Collections.emptyList())
                    .note("Đã nhận tên sản phẩm trực tiếp.")
                    .build();
        }

        String normalizedUrl = stripTrackingParams(raw);
        String slugTitle = extractTitleFromUrlSlug(normalizedUrl);
        List<String> images = new ArrayList<>();
        String fetchedTitle = null;
        String note = null;

        try {
            URI uri = URI.create(normalizedUrl);
            if (!isSafePublicHost(uri.getHost())) {
                note = "Link không hợp lệ hoặc thuộc mạng nội bộ — đã trích xuất tên sản phẩm từ đường dẫn.";
            } else {
                String html = fetchPublicPageSnippet(uri);
                if (html != null && !html.isBlank()) {
                    fetchedTitle = extractMetaContent(OG_TITLE_PATTERN, html);
                    if (fetchedTitle == null || fetchedTitle.isBlank()) {
                        fetchedTitle = extractMetaContent(HTML_TITLE_PATTERN, html);
                    }
                    String ogImg = extractMetaContent(OG_IMAGE_PATTERN, html);
                    if (ogImg != null && (ogImg.startsWith("http://") || ogImg.startsWith("https://"))) {
                        images.add(ogImg);
                    }
                }
            }
        } catch (Exception ex) {
            log.debug("Could not fetch product OpenGraph metadata for {}: {}", normalizedUrl, ex.getMessage());
        }

        String finalName = firstNonBlank(fetchedTitle, slugTitle, "Sản phẩm từ " + platform);
        if (note == null) {
            note = images.isEmpty()
                    ? "Đã nhận link " + platform + ". Sàn TMĐT có thể chặn bot tự động, bạn hãy bổ sung thêm 1–4 ảnh sản phẩm để AI bám sát ngoại hình hơn."
                    : "Đã trích xuất thông tin & ảnh đại diện từ " + platform + ".";
        }

        return SalesAnalyzeProductResponse.builder()
                .platform(platform)
                .productName(finalName)
                .normalizedUrl(normalizedUrl)
                .extractedImages(images)
                .note(note)
                .build();
    }

    @Override
    @Transactional
    public SalesStoryboardResponse createStoryboard(User user, CreateSalesStoryboardRequest request) {
        MarketingFeatureConfig mCfg = ensureSalesActive();
        List<String> productImages = cleanStringList(request.getProductImages(), 4);
        List<String> contextImages = cleanStringList(request.getContextImages(), 4);
        String productName = trimToNull(request.getProductName());
        String productUrl = trimToNull(request.getProductUrl());

        if (productImages.isEmpty() && productName == null && productUrl == null) {
            throw new IllegalArgumentException("Cần ảnh sản phẩm hoặc link / tên sản phẩm ở bước 1.");
        }

        String effectiveProductName = productName != null
                ? productName
                : (productUrl != null ? extractTitleFromUrlSlug(productUrl) : "Sản phẩm tham chiếu");
        if (effectiveProductName == null || effectiveProductName.isBlank()) {
            effectiveProductName = "Sản phẩm tham chiếu";
        }
        request.setProductName(effectiveProductName);

        AiModel model = aiModelRepository.findById(request.getModelId().trim())
                .orElseThrow(() -> new ResourceNotFoundException("AiModel", "id", request.getModelId()));

        int maxAllowedScenes = (mCfg != null && mCfg.getSalesMaxScenes() != null)
                ? Math.max(1, Math.min(4, mCfg.getSalesMaxScenes()))
                : 4;
        int sceneCount = request.getSceneCount() != null
                ? Math.max(1, Math.min(maxAllowedScenes, request.getSceneCount()))
                : 1;
        int targetSeconds = parseSeconds(request.getDuration(), 10);

        List<String> combinedRefs = combineRefs(productImages, contextImages);

        String preferredMode = resolvePreferredMode(model, !combinedRefs.isEmpty());
        BigDecimal perScenePrice = aiGatewayService.calculatePrice(
                model.getId(),
                preferredMode,
                request.getResolution(),
                request.getDuration(),
                null
        );
        BigDecimal estimatedTotal = perScenePrice.multiply(BigDecimal.valueOf(sceneCount));

        Project project = request.getProjectId() != null
                ? projectRepository.findByIdAndUserId(request.getProjectId(), user.getId()).orElse(null)
                : null;

        SalesTvcSettingsDto tvcSettings = SalesPromptCatalog.defaultTvcSettings(request);
        StoryboardSynthesisResult synthesis = synthesizeScenes(request, sceneCount, targetSeconds, combinedRefs, tvcSettings);
        List<SalesConceptDto> concepts = SalesPromptCatalog.buildConceptVariants(
                request, synthesis.scenes(), tvcSettings, targetSeconds, combinedRefs
        );
        SalesConceptDto defaultConcept = concepts.get(0);
        List<SalesSceneDto> initialScenes = defaultConcept.getScenes() != null
                ? defaultConcept.getScenes()
                : synthesis.scenes();
        tvcSettings.setTtsScript(joinVoiceoverScript(initialScenes));

        String templateTitle = SalesPromptCatalog.resolveTemplateTitle(request.getTemplateId());

        SalesStoryboard entity = SalesStoryboard.builder()
                .storyboardUuid("sales_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16))
                .user(user)
                .projectId(project != null ? project.getId() : null)
                .projectName(project != null ? project.getName() : null)
                .productName(truncate(effectiveProductName, 290))
                .productUrl(truncate(productUrl, 980))
                .productImagesJson(writeJson(productImages, "[]"))
                .contextImagesJson(writeJson(contextImages, "[]"))
                .sellingPrice(truncate(trimToNull(request.getSellingPrice()), 64))
                .originalPrice(truncate(trimToNull(request.getOriginalPrice()), 64))
                .uspText(trimToNull(request.getUspText()))
                .scriptStyle(truncate(firstNonBlank(request.getScriptStyle(), "ugc-review"), 64))
                .templateId(truncate(firstNonBlank(request.getTemplateId(), "hook-sp-benefit-cta"), 64))
                .templateTitle(truncate(templateTitle, 180))
                .sceneCount(sceneCount)
                .voiceId(truncate(firstNonBlank(request.getVoiceId(), "nu-mien-bac"), 64))
                .musicTrackJson(request.getMusicTrack() != null ? writeJson(request.getMusicTrack(), "{}") : null)
                .bgmVolume(resolveEffectiveBgmVolume(request.getBgmVolume()))
                .videoModelId(model.getId())
                .videoModelName(truncate(model.getName(), 180))
                .duration(truncate(trimToNull(request.getDuration()), 20))
                .resolution(truncate(trimToNull(request.getResolution()), 20))
                .aspectRatio(truncate(trimToNull(request.getAspectRatio()), 20))
                .hookHeadline(truncate(synthesis.hookHeadline(), 290))
                .generatedBy(synthesis.generatedBy())
                .aiNote(synthesis.aiNote())
                .scenesJson(writeJson(initialScenes, "[]"))
                .estimatedCost(estimatedTotal)
                .status("DRAFT")
                .currentStep(Boolean.TRUE.equals(request.getRenderImmediately()) ? "render" : "concept")
                .selectedConceptId(defaultConcept.getId())
                .conceptsJson(writeJson(concepts, "[]"))
                .tvcSettingsJson(writeJson(tvcSettings, "{}"))
                .build();

        SalesStoryboard saved = storyboardRepository.save(entity);

        if (Boolean.TRUE.equals(request.getRenderImmediately())) {
            for (SalesSceneDto sc : initialScenes) {
                sc.setApproved(true);
            }
            saved.setScenesJson(writeJson(initialScenes, "[]"));
            storyboardRepository.save(saved);
            return renderStoryboard(user, saved.getStoryboardUuid(), new RenderSalesStoryboardRequest());
        }

        return mapToResponse(saved, fetchAvailableBalance(user), Collections.emptyMap());
    }

    @Override
    @Transactional
    public SalesStoryboardResponse selectConcept(User user, String storyboardUuid, SelectSalesConceptRequest request) {
        SalesStoryboard entity = findOwnedStoryboard(user, storyboardUuid);
        List<SalesConceptDto> concepts = ensureConcepts(entity);
        SalesConceptDto chosen = concepts.stream()
                .filter(c -> c.getId().equalsIgnoreCase(request.getConceptId().trim()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy concept: " + request.getConceptId()));

        List<SalesSceneDto> existingScenes = readScenes(entity.getScenesJson());
        List<SalesSceneDto> conceptScenes = chosen.getScenes() != null ? chosen.getScenes() : Collections.emptyList();

        List<SalesSceneDto> mergedScenes = new ArrayList<>();
        for (int i = 0; i < Math.max(existingScenes.size(), conceptScenes.size()); i++) {
            SalesSceneDto existing = i < existingScenes.size() ? existingScenes.get(i) : null;
            SalesSceneDto templateScene = i < conceptScenes.size() ? conceptScenes.get(i) : null;

            if (existing != null && ("COMPLETED".equalsIgnoreCase(existing.getStatus())
                    || "PROCESSING".equalsIgnoreCase(existing.getStatus())
                    || "QUEUED".equalsIgnoreCase(existing.getStatus()))) {
                mergedScenes.add(existing);
            } else if (templateScene != null) {
                SalesSceneDto copy = copyScene(templateScene);
                if (existing != null) {
                    copy.setStillImageUrl(existing.getStillImageUrl());
                    copy.setStillJobUuid(existing.getStillJobUuid());
                    copy.setStillStatus(existing.getStillStatus());
                    copy.setStillApproved(existing.getStillApproved());
                }
                mergedScenes.add(copy);
            } else if (existing != null) {
                mergedScenes.add(existing);
            }
        }

        SalesTvcSettingsDto tvc = readTvcSettings(entity);
        tvc.setTtsScript(joinVoiceoverScript(mergedScenes));

        entity.setSelectedConceptId(chosen.getId());
        entity.setCurrentStep("scenes");
        entity.setScenesJson(writeJson(mergedScenes, "[]"));
        entity.setTvcSettingsJson(writeJson(tvc, "{}"));
        SalesStoryboard saved = storyboardRepository.save(entity);
        return mapToResponse(saved, fetchAvailableBalance(user), fetchJobsMap(user, mergedScenes));
    }

    @Override
    @Transactional
    public SalesStoryboardResponse regenerateScript(User user, String storyboardUuid) {
        ensureSalesActive();
        SalesStoryboard entity = findOwnedStoryboard(user, storyboardUuid);
        CreateSalesStoryboardRequest req = toCreationRequest(entity);
        int sceneCount = entity.getSceneCount() != null ? Math.max(1, Math.min(4, entity.getSceneCount())) : 1;
        int targetSeconds = parseSeconds(entity.getDuration(), 10);
        List<String> combinedRefs = combineRefs(
                readStringList(entity.getProductImagesJson()),
                readStringList(entity.getContextImagesJson())
        );

        SalesTvcSettingsDto tvc = readTvcSettings(entity);
        StoryboardSynthesisResult synthesis = synthesizeScenes(req, sceneCount, targetSeconds, combinedRefs, tvc);
        List<SalesConceptDto> concepts = SalesPromptCatalog.buildConceptVariants(
                req, synthesis.scenes(), tvc, targetSeconds, combinedRefs
        );

        String selectedId = firstNonBlank(entity.getSelectedConceptId(), "concept-primary");
        SalesConceptDto activeConcept = concepts.stream()
                .filter(c -> c.getId().equalsIgnoreCase(selectedId))
                .findFirst()
                .orElse(concepts.get(0));

        List<SalesSceneDto> existing = readScenes(entity.getScenesJson());
        List<SalesSceneDto> nextScenes = new ArrayList<>();
        List<SalesSceneDto> source = activeConcept.getScenes() != null ? activeConcept.getScenes() : synthesis.scenes();
        for (int i = 0; i < source.size(); i++) {
            SalesSceneDto cur = i < existing.size() ? existing.get(i) : null;
            if (cur != null && ("COMPLETED".equalsIgnoreCase(cur.getStatus())
                    || "PROCESSING".equalsIgnoreCase(cur.getStatus())
                    || "QUEUED".equalsIgnoreCase(cur.getStatus()))) {
                nextScenes.add(cur);
            } else {
                nextScenes.add(copyScene(source.get(i)));
            }
        }

        tvc.setTtsScript(joinVoiceoverScript(nextScenes));
        entity.setHookHeadline(truncate(synthesis.hookHeadline(), 290));
        entity.setGeneratedBy(synthesis.generatedBy());
        entity.setAiNote(synthesis.aiNote());
        entity.setConceptsJson(writeJson(concepts, "[]"));
        entity.setSelectedConceptId(activeConcept.getId());
        entity.setScenesJson(writeJson(nextScenes, "[]"));
        entity.setTvcSettingsJson(writeJson(tvc, "{}"));
        if (!"concept".equalsIgnoreCase(entity.getCurrentStep())) {
            entity.setCurrentStep("scenes");
        }
        SalesStoryboard saved = storyboardRepository.save(entity);
        return mapToResponse(saved, fetchAvailableBalance(user), fetchJobsMap(user, nextScenes));
    }

    @Override
    @Transactional
    public SalesStoryboardResponse updateStep(User user, String storyboardUuid, UpdateSalesStepRequest request) {
        SalesStoryboard entity = findOwnedStoryboard(user, storyboardUuid);
        String step = request.getStep() != null ? request.getStep().trim().toLowerCase(Locale.ROOT) : "concept";
        if (!VALID_STEPS.contains(step)) {
            throw new IllegalArgumentException("Bước không hợp lệ: " + request.getStep());
        }
        entity.setCurrentStep(step);
        SalesStoryboard saved = storyboardRepository.save(entity);
        List<SalesSceneDto> scenes = readScenes(saved.getScenesJson());
        return mapToResponse(saved, fetchAvailableBalance(user), fetchJobsMap(user, scenes));
    }

    @Override
    @Transactional
    public SalesStoryboardResponse updateTvcSettings(User user, String storyboardUuid, SalesTvcSettingsDto incoming) {
        SalesStoryboard entity = findOwnedStoryboard(user, storyboardUuid);
        SalesTvcSettingsDto current = readTvcSettings(entity);
        if (incoming != null) {
            if (incoming.getKeepCharacterConsistent() != null) current.setKeepCharacterConsistent(incoming.getKeepCharacterConsistent());
            if (incoming.getCharacterDesc() != null) current.setCharacterDesc(incoming.getCharacterDesc());
            if (incoming.getWorldDesc() != null) current.setWorldDesc(incoming.getWorldDesc());
            if (incoming.getProductAnchor() != null) current.setProductAnchor(incoming.getProductAnchor());
            if (incoming.getLogoMode() != null) current.setLogoMode(incoming.getLogoMode());
            if (incoming.getLogoUrl() != null) current.setLogoUrl(trimToNull(incoming.getLogoUrl()));
            if (incoming.getLogoPosition() != null) current.setLogoPosition(incoming.getLogoPosition());
            if (incoming.getLogoWidthPct() != null) current.setLogoWidthPct(Math.max(8, Math.min(40, incoming.getLogoWidthPct())));
            if (incoming.getHeroImageUrl() != null) current.setHeroImageUrl(trimToNull(incoming.getHeroImageUrl()));
            if (incoming.getRefPackFrontUrl() != null) current.setRefPackFrontUrl(trimToNull(incoming.getRefPackFrontUrl()));
            if (incoming.getRefPackThreeQuarterUrl() != null) current.setRefPackThreeQuarterUrl(trimToNull(incoming.getRefPackThreeQuarterUrl()));
            if (incoming.getRefPackSideUrl() != null) current.setRefPackSideUrl(trimToNull(incoming.getRefPackSideUrl()));
            if (incoming.getVoiceBrief() != null) current.setVoiceBrief(incoming.getVoiceBrief());
            if (incoming.getMusicBrief() != null) current.setMusicBrief(incoming.getMusicBrief());
            if (incoming.getVoiceId() != null && !incoming.getVoiceId().isBlank()) {
                entity.setVoiceId(truncate(incoming.getVoiceId().trim(), 64));
                current.setVoiceId(entity.getVoiceId());
            }
            if (incoming.getTtsEnabled() != null) current.setTtsEnabled(incoming.getTtsEnabled());
            if (incoming.getTtsProvider() != null) current.setTtsProvider(incoming.getTtsProvider());
            if (incoming.getTtsModelId() != null) current.setTtsModelId(incoming.getTtsModelId());
            if (incoming.getTtsVoiceId() != null) current.setTtsVoiceId(incoming.getTtsVoiceId());
            if (incoming.getTtsLanguageCode() != null) current.setTtsLanguageCode(incoming.getTtsLanguageCode());
            if (incoming.getTtsSpeed() != null) current.setTtsSpeed(incoming.getTtsSpeed());
            if (incoming.getTtsPitch() != null) current.setTtsPitch(incoming.getTtsPitch());
            if (incoming.getTtsEmotion() != null) current.setTtsEmotion(incoming.getTtsEmotion());
            if (incoming.getTtsScript() != null) current.setTtsScript(incoming.getTtsScript());
            if (incoming.getTtsAudioUrl() != null) current.setTtsAudioUrl(trimToNull(incoming.getTtsAudioUrl()));
            if (incoming.getTtsSrtContent() != null) current.setTtsSrtContent(incoming.getTtsSrtContent());
            if (incoming.getCtaText() != null) current.setCtaText(incoming.getCtaText());
            if (incoming.getExportAspectRatio() != null) {
                current.setExportAspectRatio(incoming.getExportAspectRatio());
                entity.setAspectRatio(truncate(trimToNull(incoming.getExportAspectRatio()), 20));
            }
            if (incoming.getSuperText() != null) current.setSuperText(incoming.getSuperText());
            if (incoming.getAllowTextOnVideo() != null) current.setAllowTextOnVideo(incoming.getAllowTextOnVideo());
            if (incoming.getSequentialFrameChain() != null) current.setSequentialFrameChain(incoming.getSequentialFrameChain());
            if (incoming.getBurnSubtitles() != null) current.setBurnSubtitles(incoming.getBurnSubtitles());
            if (incoming.getImageModelId() != null) current.setImageModelId(trimToNull(incoming.getImageModelId()));
        }

        // Rebuild concept variants and refresh unrendered scene prompts so locks immediately propagate
        CreateSalesStoryboardRequest req = toCreationRequest(entity);
        int targetSeconds = parseSeconds(entity.getDuration(), 10);
        List<String> combinedRefs = combineRefs(
                readStringList(entity.getProductImagesJson()),
                readStringList(entity.getContextImagesJson())
        );
        List<SalesSceneDto> existingScenes = readScenes(entity.getScenesJson());
        List<SalesConceptDto> refreshedConcepts = SalesPromptCatalog.buildConceptVariants(
                req, existingScenes, current, targetSeconds, combinedRefs
        );
        String activeId = firstNonBlank(entity.getSelectedConceptId(), "concept-primary");
        SalesConceptDto activeConcept = refreshedConcepts.stream()
                .filter(c -> c.getId().equalsIgnoreCase(activeId))
                .findFirst()
                .orElse(refreshedConcepts.get(0));

        List<SalesSceneDto> conceptScenes = activeConcept.getScenes() != null ? activeConcept.getScenes() : Collections.emptyList();
        for (int i = 0; i < existingScenes.size() && i < conceptScenes.size(); i++) {
            SalesSceneDto sc = existingScenes.get(i);
            if (!"PROCESSING".equalsIgnoreCase(sc.getStatus()) && !"QUEUED".equalsIgnoreCase(sc.getStatus())) {
                sc.setVisualPrompt(conceptScenes.get(i).getVisualPrompt());
                if (sc.getStillStatus() == null || "NONE".equalsIgnoreCase(sc.getStillStatus()) || "FAILED".equalsIgnoreCase(sc.getStillStatus())) {
                    sc.setStillPrompt(conceptScenes.get(i).getStillPrompt());
                }
            }
        }

        entity.setConceptsJson(writeJson(refreshedConcepts, "[]"));
        entity.setScenesJson(writeJson(existingScenes, "[]"));
        entity.setTvcSettingsJson(writeJson(current, "{}"));
        SalesStoryboard saved = storyboardRepository.save(entity);
        return mapToResponse(saved, fetchAvailableBalance(user), fetchJobsMap(user, existingScenes));
    }

    @Override
    @Transactional
    public SalesStoryboardResponse updateScenes(User user, String storyboardUuid, UpdateSalesScenesRequest request) {
        SalesStoryboard entity = findOwnedStoryboard(user, storyboardUuid);

        List<SalesSceneDto> existing = readScenes(entity.getScenesJson());
        Map<Integer, SalesSceneDto> byNum = new LinkedHashMap<>();
        for (SalesSceneDto s : existing) {
            byNum.put(s.getSceneNumber(), s);
        }

        for (SalesSceneDto incoming : request.getScenes()) {
            if (incoming == null || incoming.getSceneNumber() == null) continue;
            SalesSceneDto target = byNum.get(incoming.getSceneNumber());
            if (target == null) continue;

            if (incoming.getStillPrompt() != null && !"COMPLETED".equalsIgnoreCase(target.getStillStatus())) {
                target.setStillPrompt(incoming.getStillPrompt().trim());
            }
            if (incoming.getApproved() != null) {
                target.setApproved(incoming.getApproved());
            }
            if ("COMPLETED".equalsIgnoreCase(target.getStatus()) || "PROCESSING".equalsIgnoreCase(target.getStatus())) {
                continue;
            }
            if (incoming.getTitle() != null) target.setTitle(incoming.getTitle().trim());
            if (incoming.getVisualPrompt() != null) target.setVisualPrompt(incoming.getVisualPrompt().trim());
            if (incoming.getVoiceoverText() != null) target.setVoiceoverText(incoming.getVoiceoverText().trim());
            if (incoming.getOnScreenText() != null) target.setOnScreenText(incoming.getOnScreenText().trim());
            if (incoming.getCameraDirection() != null) target.setCameraDirection(incoming.getCameraDirection().trim());
            if (incoming.getDurationSeconds() != null && incoming.getDurationSeconds() > 0) {
                target.setDurationSeconds(incoming.getDurationSeconds());
            }
            if (incoming.getReferenceImages() != null) {
                target.setReferenceImages(cleanStringList(incoming.getReferenceImages(), 6));
            }
        }

        List<SalesSceneDto> updatedList = new ArrayList<>(byNum.values());
        entity.setScenesJson(writeJson(updatedList, "[]"));
        SalesStoryboard saved = storyboardRepository.save(entity);
        return mapToResponse(saved, fetchAvailableBalance(user), fetchJobsMap(user, updatedList));
    }

    @Override
    @Transactional
    public SalesStoryboardResponse approveScenes(User user, String storyboardUuid, ApproveSalesScenesRequest request) {
        SalesStoryboard entity = findOwnedStoryboard(user, storyboardUuid);
        ApproveSalesScenesRequest safeReq = request != null ? request : new ApproveSalesScenesRequest();
        boolean approved = !Boolean.FALSE.equals(safeReq.getApproved());
        Set<Integer> filter = (safeReq.getSceneNumbers() != null && !safeReq.getSceneNumbers().isEmpty())
                ? new HashSet<>(safeReq.getSceneNumbers())
                : null;

        List<SalesSceneDto> scenes = readScenes(entity.getScenesJson());
        for (SalesSceneDto sc : scenes) {
            if (filter == null || filter.contains(sc.getSceneNumber())) {
                sc.setApproved(approved);
            }
        }

        boolean allApproved = !scenes.isEmpty() && scenes.stream().allMatch(s -> Boolean.TRUE.equals(s.getApproved()));
        if (allApproved && ("concept".equalsIgnoreCase(entity.getCurrentStep()) || "scenes".equalsIgnoreCase(entity.getCurrentStep()))) {
            entity.setCurrentStep("storyboard");
        }

        entity.setScenesJson(writeJson(scenes, "[]"));
        SalesStoryboard saved = storyboardRepository.save(entity);
        return mapToResponse(saved, fetchAvailableBalance(user), fetchJobsMap(user, scenes));
    }

    @Override
    @Transactional
    public SalesStoryboardResponse generateStills(User user, String storyboardUuid, GenerateSalesStillsRequest request) {
        ensureSalesActive();
        SalesStoryboard entity = findOwnedStoryboard(user, storyboardUuid);
        AiModel imageModel = aiModelRepository.findById(request.getImageModelId().trim())
                .orElseThrow(() -> new ResourceNotFoundException("AiModel", "id", request.getImageModelId()));
        if (!Boolean.TRUE.equals(imageModel.getIsActive())) {
            throw new IllegalArgumentException("Model ảnh '" + imageModel.getName() + "' hiện đang tắt.");
        }
        if (Boolean.TRUE.equals(imageModel.getIsMaintenance())) {
            throw new IllegalArgumentException("Model ảnh '" + imageModel.getName() + "' hiện đang bảo trì.");
        }

        SalesTvcSettingsDto tvc = readTvcSettings(entity);
        tvc.setImageModelId(imageModel.getId());

        List<SalesSceneDto> scenes = readScenes(entity.getScenesJson());
        Set<Integer> filter = (request.getSceneNumbers() != null && !request.getSceneNumbers().isEmpty())
                ? new HashSet<>(request.getSceneNumbers())
                : null;

        List<String> baseRefs = buildTvcReferenceList(entity, tvc);
        Set<String> supportedModes = extractSupportedModes(imageModel);
        String targetRes = firstNonBlank(request.getResolution(), "1k");
        String targetAspect = firstNonBlank(request.getAspectRatio(), entity.getAspectRatio(), "9:16");

        SalesPromptCatalog.TemplateSpec tpl = SalesPromptCatalog.resolveTemplate(entity.getTemplateId());
        String product = firstNonBlank(entity.getProductName(), "Featured product");

        boolean anyStarted = false;
        String firstFailure = null;
        for (int idx = 0; idx < scenes.size(); idx++) {
            SalesSceneDto sc = scenes.get(idx);
            if (filter != null && !filter.contains(sc.getSceneNumber())) {
                continue;
            }
            if (filter == null && sc.getStillImageUrl() != null && !sc.getStillImageUrl().isBlank() && Boolean.TRUE.equals(sc.getStillApproved())) {
                continue;
            }

            List<String> sceneRefs = filterDispatchableRefs(
                    (sc.getReferenceImages() != null && !sc.getReferenceImages().isEmpty())
                            ? combineRefs(baseRefs, sc.getReferenceImages())
                            : baseRefs
            );
            String mode = (!sceneRefs.isEmpty() && supportedModes.contains("i2i")) ? "i2i"
                    : (supportedModes.contains("t2i") ? "t2i" : (supportedModes.isEmpty() ? "t2i" : supportedModes.iterator().next()));
            String stillFallback = SalesPromptCatalog.buildStillImagePrompt(
                    tpl, product, tvc, sc, idx, "golden_hour", ""
            );
            String prompt = firstNonBlank(sc.getStillPrompt(), stillFallback);

            try {
                AiJobResponse job = aiJobService.createImageJob(
                        user,
                        CreateImageJobRequest.builder()
                                .model(imageModel.getId())
                                .mode(mode)
                                .prompt(truncate(prompt, 950))
                                .resolution(targetRes)
                                .aspectRatio(targetAspect)
                                .projectId(entity.getProjectId())
                                .referenceImages("i2i".equals(mode) && !sceneRefs.isEmpty() ? sceneRefs : null)
                                .build()
                );

                // If cloud i2i rejected local /uploads URL or ref format, cleanly retry once with t2i
                if ("FAILED".equalsIgnoreCase(job.getStatus())
                        && "i2i".equals(mode)
                        && supportedModes.contains("t2i")) {
                    log.info("Storyboard still i2i failed for scene {} ({}), retrying with t2i",
                            sc.getSceneNumber(), job.getErrorMessage());
                    job = aiJobService.createImageJob(
                            user,
                            CreateImageJobRequest.builder()
                                    .model(imageModel.getId())
                                    .mode("t2i")
                                    .prompt(truncate(prompt, 950))
                                    .resolution(targetRes)
                                    .aspectRatio(targetAspect)
                                    .projectId(entity.getProjectId())
                                    .referenceImages(null)
                                    .build()
                    );
                }

                sc.setStillJobUuid(job.getJobUuid());
                sc.setStillStatus(job.getStatus());
                sc.setStillApproved(false);
                if ("FAILED".equalsIgnoreCase(job.getStatus())) {
                    sc.setStillImageUrl(null);
                    String err = PublicErrorMessages.GENERATION_FAILED;
                    sc.setErrorMessage(err);
                    if (firstFailure == null) firstFailure = err;
                } else {
                    String resolvedImg = firstNonBlank(job.getOutputUrl(), job.getOutputMediaUrl());
                    if (resolvedImg != null) {
                        sc.setStillImageUrl(resolvedImg);
                    }
                    sc.setErrorMessage(null);
                    anyStarted = true;
                }
            } catch (Exception ex) {
                sc.setStillStatus("FAILED");
                sc.setStillImageUrl(null);
                sc.setErrorMessage(PublicErrorMessages.GENERATION_FAILED);
                if (firstFailure == null) firstFailure = ex.getMessage();
                if (!anyStarted) {
                    entity.setScenesJson(writeJson(scenes, "[]"));
                    entity.setTvcSettingsJson(writeJson(tvc, "{}"));
                    storyboardRepository.save(entity);
                    throw new IllegalArgumentException(ex.getMessage(), ex);
                }
                break;
            }
        }

        entity.setCurrentStep("storyboard");
        entity.setScenesJson(writeJson(scenes, "[]"));
        entity.setTvcSettingsJson(writeJson(tvc, "{}"));
        SalesStoryboard saved = storyboardRepository.save(entity);
        if (!anyStarted) {
            throw new IllegalArgumentException(firstNonBlank(firstFailure, "Không thể tạo ảnh storyboard."));
        }
        return mapToResponse(saved, fetchAvailableBalance(user), fetchJobsMap(user, scenes));
    }

    @Override
    @Transactional
    public SalesStoryboardResponse approveStills(User user, String storyboardUuid, ApproveSalesStillsRequest request) {
        SalesStoryboard entity = findOwnedStoryboard(user, storyboardUuid);
        ApproveSalesStillsRequest safeReq = request != null ? request : new ApproveSalesStillsRequest();
        boolean approved = !Boolean.FALSE.equals(safeReq.getApproved());
        Set<Integer> filter = (safeReq.getSceneNumbers() != null && !safeReq.getSceneNumbers().isEmpty())
                ? new HashSet<>(safeReq.getSceneNumbers())
                : null;

        List<SalesSceneDto> scenes = readScenes(entity.getScenesJson());
        for (SalesSceneDto sc : scenes) {
            if (filter == null || filter.contains(sc.getSceneNumber())) {
                if (sc.getStillImageUrl() != null && !sc.getStillImageUrl().isBlank()) {
                    sc.setStillApproved(approved);
                }
            }
        }

        boolean allApproved = !scenes.isEmpty() && scenes.stream()
                .allMatch(s -> Boolean.TRUE.equals(s.getStillApproved()) && s.getStillImageUrl() != null);
        if (allApproved) {
            entity.setCurrentStep("render");
        }

        entity.setScenesJson(writeJson(scenes, "[]"));
        SalesStoryboard saved = storyboardRepository.save(entity);
        return mapToResponse(saved, fetchAvailableBalance(user), fetchJobsMap(user, scenes));
    }

    @Override
    @Transactional
    public SalesStoryboardResponse generateTvcImage(User user, String storyboardUuid, GenerateSalesTvcImageRequest request) {
        ensureSalesActive();
        SalesStoryboard entity = findOwnedStoryboard(user, storyboardUuid);
        AiModel imageModel = aiModelRepository.findById(request.getImageModelId().trim())
                .orElseThrow(() -> new ResourceNotFoundException("AiModel", "id", request.getImageModelId()));

        SalesTvcSettingsDto tvc = readTvcSettings(entity);
        tvc.setImageModelId(imageModel.getId());

        String identity = firstNonBlank(tvc.getCharacterDesc(), "East Asian woman, late 20s, long dark hair, dewy skin, soft white blouse");
        String world = firstNonBlank(tvc.getWorldDesc(), "clean bright commercial studio, soft natural window lighting");
        List<String> productRefs = filterDispatchableRefs(readStringList(entity.getProductImagesJson()));
        Set<String> supportedModes = extractSupportedModes(imageModel);
        String mode = (!productRefs.isEmpty() && supportedModes.contains("i2i")) ? "i2i"
                : (supportedModes.contains("t2i") ? "t2i" : "t2i");
        String targetRes = firstNonBlank(request.getResolution(), "1k");
        String targetAspect = firstNonBlank(request.getAspectRatio(), "1:1");

        if ("ref-pack".equalsIgnoreCase(request.getKind())) {
            String[] angles = {
                    "Front-facing studio character reference portrait, looking straight at camera",
                    "Three-quarter 45-degree character reference portrait, natural relaxed pose",
                    "Clean side profile character reference portrait, matching exact facial features and wardrobe"
            };
            String[] urls = new String[3];
            for (int i = 0; i < 3; i++) {
                List<String> refs = new ArrayList<>(productRefs);
                if (i > 0 && urls[0] != null && !urls[0].isBlank()) {
                    refs.add(0, urls[0]);
                }
                String prompt = angles[i] + ". Subject: " + identity + ". Background: " + world
                        + ". Consistent wardrobe and facial geometry, photorealistic 4k commercial reference sheet, no text.";
                AiJobResponse job = aiJobService.createImageJob(
                        user,
                        CreateImageJobRequest.builder()
                                .model(imageModel.getId())
                                .mode(refs.isEmpty() ? "t2i" : (supportedModes.contains("i2i") ? "i2i" : "t2i"))
                                .prompt(truncate(prompt, 900))
                                .resolution(targetRes)
                                .aspectRatio(targetAspect)
                                .projectId(entity.getProjectId())
                                .referenceImages(refs.isEmpty() ? null : refs)
                                .build()
                );
                if ("FAILED".equalsIgnoreCase(job.getStatus()) && "i2i".equals(mode) && supportedModes.contains("t2i")) {
                    job = aiJobService.createImageJob(
                            user,
                            CreateImageJobRequest.builder()
                                    .model(imageModel.getId())
                                    .mode("t2i")
                                    .prompt(truncate(prompt, 900))
                                    .resolution(targetRes)
                                    .aspectRatio(targetAspect)
                                    .projectId(entity.getProjectId())
                                    .referenceImages(null)
                                    .build()
                    );
                }
                if ("FAILED".equalsIgnoreCase(job.getStatus())) {
                    throw new IllegalArgumentException(firstNonBlank(job.getErrorMessage(), "Không thể tạo ảnh Ref Pack."));
                }
                urls[i] = firstNonBlank(job.getOutputUrl(), job.getOutputMediaUrl());
            }
            if (urls[0] != null) tvc.setRefPackFrontUrl(urls[0]);
            if (urls[1] != null) tvc.setRefPackThreeQuarterUrl(urls[1]);
            if (urls[2] != null) tvc.setRefPackSideUrl(urls[2]);
            if (tvc.getHeroImageUrl() == null && urls[0] != null) {
                tvc.setHeroImageUrl(urls[0]);
            }
        } else {
            String prompt = "Commercial hero character reference portrait. Subject: " + identity
                    + ". Environment: " + world
                    + ". Crisp facial features, consistent wardrobe, clean commercial photography, zero text.";
            AiJobResponse job = aiJobService.createImageJob(
                    user,
                    CreateImageJobRequest.builder()
                            .model(imageModel.getId())
                            .mode(mode)
                            .prompt(truncate(prompt, 900))
                            .resolution(targetRes)
                            .aspectRatio(targetAspect)
                            .projectId(entity.getProjectId())
                            .referenceImages(productRefs.isEmpty() ? null : productRefs)
                            .build()
            );
            if ("FAILED".equalsIgnoreCase(job.getStatus()) && "i2i".equals(mode) && supportedModes.contains("t2i")) {
                job = aiJobService.createImageJob(
                        user,
                        CreateImageJobRequest.builder()
                                .model(imageModel.getId())
                                .mode("t2i")
                                .prompt(truncate(prompt, 900))
                                .resolution(targetRes)
                                .aspectRatio(targetAspect)
                                .projectId(entity.getProjectId())
                                .referenceImages(null)
                                .build()
                );
            }
            if ("FAILED".equalsIgnoreCase(job.getStatus())) {
                throw new IllegalArgumentException(firstNonBlank(job.getErrorMessage(), "Không thể tạo ảnh Hero."));
            }
            tvc.setHeroJobUuid(job.getJobUuid());
            String heroUrl = firstNonBlank(job.getOutputUrl(), job.getOutputMediaUrl());
            if (heroUrl != null) {
                tvc.setHeroImageUrl(heroUrl);
            }
        }

        entity.setTvcSettingsJson(writeJson(tvc, "{}"));
        SalesStoryboard saved = storyboardRepository.save(entity);
        List<SalesSceneDto> scenes = readScenes(saved.getScenesJson());
        return mapToResponse(saved, fetchAvailableBalance(user), fetchJobsMap(user, scenes));
    }

    @Override
    @Transactional
    public SalesStoryboardResponse renderStoryboard(User user, String storyboardUuid, RenderSalesStoryboardRequest request) {
        MarketingFeatureConfig mCfg = ensureSalesActive();
        SalesStoryboard entity = findOwnedStoryboard(user, storyboardUuid);

        RenderSalesStoryboardRequest safeReq = request != null ? request : new RenderSalesStoryboardRequest();
        String targetModelId = firstNonBlank(safeReq.getModelId(), entity.getVideoModelId());
        AiModel model = aiModelRepository.findById(targetModelId)
                .orElseThrow(() -> new ResourceNotFoundException("AiModel", "id", targetModelId));

        if (!Boolean.TRUE.equals(model.getIsActive())) {
            throw new IllegalArgumentException("Model '" + model.getName() + "' hiện đang tắt.");
        }
        if (Boolean.TRUE.equals(model.getIsMaintenance())) {
            throw new IllegalArgumentException("Model '" + model.getName() + "' hiện đang bảo trì, vui lòng chọn model khác.");
        }

        String resolution = safeReq.getResolution() != null ? safeReq.getResolution() : entity.getResolution();
        String duration = safeReq.getDuration() != null ? safeReq.getDuration() : entity.getDuration();
        String aspectRatio = safeReq.getAspectRatio() != null ? safeReq.getAspectRatio() : entity.getAspectRatio();

        entity.setVideoModelId(model.getId());
        entity.setVideoModelName(truncate(model.getName(), 180));
        entity.setResolution(truncate(trimToNull(resolution), 20));
        entity.setDuration(truncate(trimToNull(duration), 20));
        entity.setAspectRatio(truncate(trimToNull(aspectRatio), 20));
        entity.setCurrentStep("render");

        SalesTvcSettingsDto tvc = readTvcSettings(entity);
        boolean sequentialChain = Boolean.TRUE.equals(tvc.getSequentialFrameChain());

        List<SalesSceneDto> scenes = readScenes(entity.getScenesJson());
        Set<Integer> filterSet = (safeReq.getSceneNumbers() != null && !safeReq.getSceneNumbers().isEmpty())
                ? new HashSet<>(safeReq.getSceneNumbers())
                : null;

        List<String> fallbackRefs = buildTvcReferenceList(entity, tvc);

        boolean anyStarted = false;
        for (int idx = 0; idx < scenes.size(); idx++) {
            SalesSceneDto scene = scenes.get(idx);
            if (filterSet != null && !filterSet.contains(scene.getSceneNumber())) {
                continue;
            }
            if ("COMPLETED".equalsIgnoreCase(scene.getStatus()) || "PROCESSING".equalsIgnoreCase(scene.getStatus())) {
                continue;
            }

            // In sequential frame-chain mode (without explicit scene override), render the next ready shot after previous completes
            if (filterSet == null && sequentialChain && scenes.size() > 1 && idx > 0) {
                SalesSceneDto prevScene = scenes.get(idx - 1);
                if (!"COMPLETED".equalsIgnoreCase(prevScene.getStatus())) {
                    continue;
                }
            }

            List<String> rawRefs = new ArrayList<>();
            if (sequentialChain && idx > 0) {
                SalesSceneDto prev = scenes.get(idx - 1);
                if (prev.getLastFrameUrl() != null && !prev.getLastFrameUrl().isBlank()) {
                    rawRefs.add(prev.getLastFrameUrl());
                }
            }
            // A generated Step 3 still is the primary visual reference for Step 4.
            // Approval controls workflow progression, not whether the image is sent to the video model.
            if (scene.getStillImageUrl() != null && !scene.getStillImageUrl().isBlank()) {
                rawRefs.add(scene.getStillImageUrl());
            }
            List<String> baseSceneRefs = (scene.getReferenceImages() != null && !scene.getReferenceImages().isEmpty())
                    ? scene.getReferenceImages()
                    : fallbackRefs;
            for (String ref : baseSceneRefs) {
                if (rawRefs.size() < 6 && !rawRefs.contains(ref)) {
                    rawRefs.add(ref);
                }
            }
            List<String> sceneRefs = filterDispatchableRefs(rawRefs);

            String dispatchMode = resolvePreferredMode(model, !sceneRefs.isEmpty());
            String scenePrompt = buildRenderPrompt(entity, scene);

            try {
                AiJobResponse job = aiJobService.createVideoJob(
                        user,
                        CreateVideoJobRequest.builder()
                                .model(model.getId())
                                .mode(dispatchMode)
                                .prompt(scenePrompt)
                                .duration(duration != null ? duration : "")
                                .resolution(resolution != null ? resolution : "")
                                .aspectRatio(aspectRatio != null ? aspectRatio : "9:16")
                                .projectId(entity.getProjectId())
                                .referenceImages(sceneRefs.isEmpty() ? null : sceneRefs)
                                .build()
                );

                scene.setApproved(true);
                scene.setVideoJobUuid(job.getJobUuid());
                scene.setStatus(job.getStatus());
                scene.setProgress(job.getProgress());
                scene.setRawOutputUrl(job.getOutputUrl());
                scene.setOutputUrl(job.getOutputUrl());
                scene.setMusicMixed(false);
                scene.setMusicMixError(null);
                scene.setErrorMessage(PublicErrorMessages.GENERATION_FAILED);
                scene.setCostCredits(job.getCostCredits());
                scene.setQaStatus("PENDING");
                anyStarted = true;

                if (Boolean.TRUE.equals(safeReq.getIncludeVoiceover())
                        && scene.getVoiceoverText() != null
                        && !scene.getVoiceoverText().isBlank()) {
                    try {
                        String voiceModel = (mCfg != null && mCfg.getSalesVoiceModelId() != null && !mCfg.getSalesVoiceModelId().isBlank())
                                ? mCfg.getSalesVoiceModelId().trim()
                                : "elevenlabs-multilingual-v2";
                        AiJobResponse voiceJob = aiJobService.createVoiceJob(
                                user,
                                CreateVoiceJobRequest.builder()
                                        .model(voiceModel)
                                        .text(scene.getVoiceoverText())
                                        .voiceId(entity.getVoiceId())
                                        .projectId(entity.getProjectId())
                                        .build()
                        );
                        scene.setVoiceJobUuid(voiceJob.getJobUuid());
                    } catch (Exception voiceEx) {
                        log.warn("Optional voiceover dispatch failed for sales scene {}: {}", scene.getSceneNumber(), voiceEx.getMessage());
                    }
                }
            } catch (Exception ex) {
                scene.setStatus("FAILED");
                scene.setErrorMessage(PublicErrorMessages.GENERATION_FAILED);
                if (!anyStarted) {
                    entity.setScenesJson(writeJson(scenes, "[]"));
                    entity.setStatus(deriveOverallStatus(scenes));
                    storyboardRepository.save(entity);
                    throw new IllegalArgumentException(ex.getMessage(), ex);
                }
                break;
            }
        }

        mixReadyScenes(entity, scenes);

        entity.setStatus(deriveOverallStatus(scenes));
        entity.setScenesJson(writeJson(scenes, "[]"));
        SalesStoryboard saved = storyboardRepository.save(entity);
        return mapToResponse(saved, fetchAvailableBalance(user), fetchJobsMap(user, scenes));
    }

    @Override
    @Transactional
    public SalesStoryboardResponse qaScene(User user, String storyboardUuid, QaSalesSceneRequest request) {
        SalesStoryboard entity = findOwnedStoryboard(user, storyboardUuid);
        List<SalesSceneDto> scenes = readScenes(entity.getScenesJson());
        SalesSceneDto target = scenes.stream()
                .filter(s -> Objects.equals(s.getSceneNumber(), request.getSceneNumber()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy cảnh số " + request.getSceneNumber()));

        String decision = request.getDecision().trim().toUpperCase(Locale.ROOT);
        if ("APPROVED".equals(decision)) {
            if (!"COMPLETED".equalsIgnoreCase(target.getStatus())) {
                throw new IllegalArgumentException("Chỉ có thể QA chấp nhận cảnh đã render xong.");
            }
            target.setQaStatus("APPROVED");
            String videoSrc = firstNonBlank(target.getRawOutputUrl(), target.getOutputUrl());
            if (videoSrc != null && ffmpegMediaService.isAvailable()) {
                FfmpegMediaService.MixOutcome frameRes = ffmpegMediaService.extractLastFrame(
                        videoSrc,
                        entity.getStoryboardUuid() + "_s" + target.getSceneNumber()
                );
                if (frameRes.success()) {
                    target.setLastFrameUrl(frameRes.outputUrl());
                }
            }
            boolean allApproved = scenes.stream().allMatch(s -> "APPROVED".equalsIgnoreCase(s.getQaStatus()));
            entity.setCurrentStep(allApproved ? "done" : "qa");
            entity.setScenesJson(writeJson(scenes, "[]"));
            SalesStoryboard saved = storyboardRepository.save(entity);
            return mapToResponse(saved, fetchAvailableBalance(user), fetchJobsMap(user, scenes));
        }

        // REJECTED -> reset scene so user can re-render
        target.setQaStatus("REJECTED");
        target.setStatus("DRAFT");
        target.setProgress(0);
        target.setVideoJobUuid(null);
        target.setOutputUrl(null);
        target.setRawOutputUrl(null);
        target.setMusicMixed(false);
        target.setMusicMixError(null);
        target.setErrorMessage(null);
        target.setLastFrameUrl(null);
        entity.setFinalVideoUrl(null);
        entity.setCurrentStep("render");
        entity.setStatus(deriveOverallStatus(scenes));
        entity.setScenesJson(writeJson(scenes, "[]"));
        SalesStoryboard saved = storyboardRepository.save(entity);

        if (Boolean.TRUE.equals(request.getAutoRerender())) {
            return renderStoryboard(user, storyboardUuid, RenderSalesStoryboardRequest.builder()
                    .sceneNumbers(List.of(request.getSceneNumber()))
                    .build());
        }
        return mapToResponse(saved, fetchAvailableBalance(user), fetchJobsMap(user, scenes));
    }

    @Override
    @Transactional
    public List<SalesStoryboardResponse> getQueue(User user, int limit) {
        int safeLimit = Math.max(1, Math.min(50, limit));
        List<SalesStoryboard> storyboards = storyboardRepository.findByUserIdOrderByCreatedAtDesc(
                user.getId(),
                PageRequest.of(0, safeLimit)
        );
        if (storyboards.isEmpty()) {
            return Collections.emptyList();
        }

        List<String> allJobUuids = new ArrayList<>();
        Map<String, List<SalesSceneDto>> scenesByBoard = new HashMap<>();
        Map<String, SalesTvcSettingsDto> tvcByBoard = new HashMap<>();
        for (SalesStoryboard sb : storyboards) {
            List<SalesSceneDto> parsed = readScenes(sb.getScenesJson());
            scenesByBoard.put(sb.getStoryboardUuid(), parsed);
            SalesTvcSettingsDto tvc = readTvcSettings(sb);
            tvcByBoard.put(sb.getStoryboardUuid(), tvc);
            if (tvc.getHeroJobUuid() != null && !tvc.getHeroJobUuid().isBlank()) {
                allJobUuids.add(tvc.getHeroJobUuid());
            }
            for (SalesSceneDto sc : parsed) {
                if (sc.getVideoJobUuid() != null && !sc.getVideoJobUuid().isBlank()) {
                    allJobUuids.add(sc.getVideoJobUuid());
                }
                if (sc.getStillJobUuid() != null && !sc.getStillJobUuid().isBlank()) {
                    allJobUuids.add(sc.getStillJobUuid());
                }
            }
        }

        Map<String, AiJob> jobByUuid = new HashMap<>();
        if (!allJobUuids.isEmpty()) {
            for (AiJob j : aiJobRepository.findByJobUuidInAndUserId(allJobUuids, user.getId())) {
                jobByUuid.put(j.getJobUuid(), j);
            }
        }

        BigDecimal balance = fetchAvailableBalance(user);
        List<SalesStoryboardResponse> responses = new ArrayList<>(storyboards.size());
        for (SalesStoryboard sb : storyboards) {
            List<SalesSceneDto> scenes = scenesByBoard.getOrDefault(sb.getStoryboardUuid(), Collections.emptyList());
            SalesTvcSettingsDto tvc = tvcByBoard.get(sb.getStoryboardUuid());
            boolean synced = mergeJobStatusIntoScenes(scenes, jobByUuid);
            boolean syncedTvc = syncTvcJobStatus(tvc, jobByUuid);
            boolean mixedNow = mixReadyScenes(sb, scenes);
            String derived = deriveOverallStatus(scenes);
            if (synced || syncedTvc || mixedNow || !derived.equals(sb.getStatus())) {
                sb.setScenesJson(writeJson(scenes, "[]"));
                if (syncedTvc) {
                    sb.setTvcSettingsJson(writeJson(tvc, "{}"));
                }
                sb.setStatus(derived);
                storyboardRepository.save(sb);
            }
            responses.add(mapToResponse(sb, balance, jobByUuid));
        }
        return responses;
    }

    @Override
    @Transactional
    public SalesStoryboardResponse mixAudio(User user, String storyboardUuid, MixSalesAudioRequest request) {
        SalesStoryboard entity = findOwnedStoryboard(user, storyboardUuid);

        MixSalesAudioRequest safeReq = request != null ? request : new MixSalesAudioRequest();
        if (safeReq.getMusicTrack() != null) {
            entity.setMusicTrackJson(safeReq.getMusicTrack().isEmpty()
                    ? null
                    : writeJson(safeReq.getMusicTrack(), "{}"));
        }
        if (safeReq.getBgmVolume() != null) {
            entity.setBgmVolume(resolveEffectiveBgmVolume(safeReq.getBgmVolume()));
        }

        List<SalesSceneDto> scenes = readScenes(entity.getScenesJson());
        Map<String, AiJob> jobByUuid = fetchJobsMap(user, scenes);
        mergeJobStatusIntoScenes(scenes, jobByUuid);

        Map<String, Object> trackMap = readMap(entity.getMusicTrackJson());
        String musicUrl = extractMusicField(trackMap, "url");
        String trackId = extractMusicField(trackMap, "id");
        double bgmVolume = resolveEffectiveBgmVolume(entity.getBgmVolume());

        Set<Integer> targetScenes = (safeReq.getSceneNumbers() != null && !safeReq.getSceneNumbers().isEmpty())
                ? new HashSet<>(safeReq.getSceneNumbers())
                : null;

        for (SalesSceneDto sc : scenes) {
            if (targetScenes != null && !targetScenes.contains(sc.getSceneNumber())) {
                continue;
            }
            if (!"COMPLETED".equalsIgnoreCase(sc.getStatus())) {
                continue;
            }
            String rawUrl = firstNonBlank(sc.getRawOutputUrl(), sc.getOutputUrl());
            if (rawUrl == null) {
                continue;
            }
            sc.setRawOutputUrl(rawUrl);

            if (musicUrl == null || bgmVolume < 0.005) {
                sc.setOutputUrl(rawUrl);
                sc.setMusicMixed(false);
                sc.setMusicMixError(null);
                continue;
            }

            FfmpegMediaService.MixOutcome outcome = ffmpegMediaService.mixBackgroundMusic(
                    rawUrl,
                    musicUrl,
                    trackId,
                    bgmVolume,
                    entity.getStoryboardUuid() + "_s" + sc.getSceneNumber()
            );
            if (outcome.success()) {
                sc.setOutputUrl(outcome.outputUrl());
                sc.setMusicMixed(true);
                sc.setMusicMixError(null);
            } else {
                sc.setOutputUrl(rawUrl);
                sc.setMusicMixed(false);
                sc.setMusicMixError(outcome.errorMessage());
            }
        }

        entity.setFinalVideoUrl(null);
        entity.setFinalVideoError(null);
        entity.setScenesJson(writeJson(scenes, "[]"));
        SalesStoryboard saved = storyboardRepository.save(entity);
        return mapToResponse(saved, fetchAvailableBalance(user), jobByUuid);
    }

    @Override
    @Transactional
    public SalesStoryboardResponse exportFinalVideo(User user, String storyboardUuid, ExportSalesFinalRequest request) {
        SalesStoryboard entity = findOwnedStoryboard(user, storyboardUuid);

        ExportSalesFinalRequest safeReq = request != null ? request : new ExportSalesFinalRequest();
        if (safeReq.getMusicTrack() != null) {
            entity.setMusicTrackJson(safeReq.getMusicTrack().isEmpty()
                    ? null
                    : writeJson(safeReq.getMusicTrack(), "{}"));
        }
        if (safeReq.getBgmVolume() != null) {
            entity.setBgmVolume(resolveEffectiveBgmVolume(safeReq.getBgmVolume()));
        }

        List<SalesSceneDto> scenes = readScenes(entity.getScenesJson());
        Map<String, AiJob> jobByUuid = fetchJobsMap(user, scenes);
        mergeJobStatusIntoScenes(scenes, jobByUuid);

        List<String> completedRawUrls = scenes.stream()
                .filter(sc -> "COMPLETED".equalsIgnoreCase(sc.getStatus()))
                .sorted(Comparator.comparing(sc -> sc.getSceneNumber() != null ? sc.getSceneNumber() : 0))
                .map(sc -> firstNonBlank(sc.getRawOutputUrl(), sc.getOutputUrl()))
                .filter(Objects::nonNull)
                .toList();

        if (completedRawUrls.isEmpty()) {
            throw new IllegalArgumentException("Chưa có cảnh video nào hoàn thành để ghép.");
        }

        Map<String, Object> trackMap = readMap(entity.getMusicTrackJson());
        String musicUrl = extractMusicField(trackMap, "url");
        String trackId = extractMusicField(trackMap, "id");
        double bgmVolume = resolveEffectiveBgmVolume(entity.getBgmVolume());

        String exportKey = "export:" + entity.getStoryboardUuid();
        if (!inFlightMixKeys.add(exportKey)) {
            throw new IllegalArgumentException("Video hoàn chỉnh đang được xử lý ghép, vui lòng đợi vài giây.");
        }
        try {
            FfmpegMediaService.MixOutcome outcome = ffmpegMediaService.exportConcatenatedVideo(
                    completedRawUrls,
                    musicUrl,
                    trackId,
                    bgmVolume,
                    entity.getStoryboardUuid()
            );
            if (!outcome.success()) {
                entity.setFinalVideoError(outcome.errorMessage());
            } else {
                String finalUrl = outcome.outputUrl();
                SalesTvcSettingsDto tvc = readTvcSettings(entity);
                boolean applyLogo = "placeholder".equalsIgnoreCase(tvc.getLogoMode())
                        && tvc.getLogoUrl() != null && !tvc.getLogoUrl().isBlank();
                boolean applyTts = Boolean.TRUE.equals(tvc.getTtsEnabled())
                        && tvc.getTtsAudioUrl() != null && !tvc.getTtsAudioUrl().isBlank();
                boolean applySrt = Boolean.TRUE.equals(tvc.getBurnSubtitles())
                        && tvc.getTtsSrtContent() != null && !tvc.getTtsSrtContent().isBlank();
                String targetAspect = trimToNull(tvc.getExportAspectRatio());

                boolean applyAspectChange = targetAspect != null
                        && entity.getAspectRatio() != null
                        && !targetAspect.equalsIgnoreCase(entity.getAspectRatio());

                if (applyLogo || applyTts || applySrt || applyAspectChange) {
                    FfmpegMediaService.MixOutcome postOutcome = ffmpegMediaService.applySalesPostProcess(
                            finalUrl,
                            new FfmpegMediaService.SalesPostSpec(
                                    applyTts ? tvc.getTtsAudioUrl() : null,
                                    tvc.getTtsSrtContent(),
                                    applySrt,
                                    applyLogo ? tvc.getLogoUrl() : null,
                                    tvc.getLogoPosition(),
                                    tvc.getLogoWidthPct() != null ? tvc.getLogoWidthPct() : 16,
                                    targetAspect,
                                    entity.getStoryboardUuid()
                            )
                    );
                    if (postOutcome != null && postOutcome.success()) {
                        finalUrl = postOutcome.outputUrl();
                        entity.setFinalVideoError(null);
                    } else if (postOutcome != null) {
                        entity.setFinalVideoError(postOutcome.errorMessage());
                    }
                } else {
                    entity.setFinalVideoError(null);
                }
                entity.setFinalVideoUrl(finalUrl);
            }
        } finally {
            inFlightMixKeys.remove(exportKey);
        }

        entity.setScenesJson(writeJson(scenes, "[]"));
        SalesStoryboard saved = storyboardRepository.save(entity);
        return mapToResponse(saved, fetchAvailableBalance(user), jobByUuid);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void handleCompletedVideoJob(String jobUuid) {
        if (jobUuid == null || jobUuid.isBlank()) {
            return;
        }
        AiJob job = aiJobRepository.findByJobUuid(jobUuid).orElse(null);
        if (job == null || !"COMPLETED".equalsIgnoreCase(job.getStatus())) {
            return;
        }
        List<SalesStoryboard> matching = storyboardRepository.findByScenesJsonContaining(jobUuid);
        for (SalesStoryboard sb : matching) {
            List<SalesSceneDto> scenes = readScenes(sb.getScenesJson());
            boolean synced = mergeJobStatusIntoScenes(scenes, Map.of(jobUuid, job));
            boolean mixedNow = mixReadyScenes(sb, scenes);
            String derived = deriveOverallStatus(scenes);
            if (synced || mixedNow || !derived.equals(sb.getStatus())) {
                sb.setScenesJson(writeJson(scenes, "[]"));
                sb.setStatus(derived);
                storyboardRepository.save(sb);
            }
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void handleCompletedImageJob(String jobUuid) {
        if (jobUuid == null || jobUuid.isBlank()) {
            return;
        }
        AiJob job = aiJobRepository.findByJobUuid(jobUuid).orElse(null);
        if (job == null || !"COMPLETED".equalsIgnoreCase(job.getStatus())) {
            return;
        }
        List<SalesStoryboard> matching = storyboardRepository.findByScenesJsonContaining(jobUuid);
        for (SalesStoryboard sb : matching) {
            List<SalesSceneDto> scenes = readScenes(sb.getScenesJson());
            boolean synced = mergeJobStatusIntoScenes(scenes, Map.of(jobUuid, job));
            if (synced) {
                sb.setScenesJson(writeJson(scenes, "[]"));
                storyboardRepository.save(sb);
            }
        }
    }

    @Override
    @Transactional
    public void deleteStoryboard(User user, String storyboardUuid) {
        SalesStoryboard entity = findOwnedStoryboard(user, storyboardUuid);
        storyboardRepository.delete(entity);
    }

    private SalesStoryboard findOwnedStoryboard(User user, String storyboardUuid) {
        return storyboardRepository.findByStoryboardUuidAndUserId(storyboardUuid, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("SalesStoryboard", "storyboardUuid", storyboardUuid));
    }

    private StoryboardSynthesisResult synthesizeScenes(
            CreateSalesStoryboardRequest req,
            int sceneCount,
            int targetSeconds,
            List<String> combinedRefs,
            SalesTvcSettingsDto tvcSettings
    ) {
        MarketingFeatureConfig mCfg = marketingConfigService != null ? marketingConfigService.getOrCreateConfig() : null;
        ScriptConfig scriptConfig = null;
        if (marketingLlmHelper != null) {
            try {
                scriptConfig = marketingLlmHelper.getSalesLlmConfig(4096);
            } catch (Exception ex) {
                log.debug("Sales Gateway LLM config unavailable, falling back to template: {}", ex.getMessage());
            }
        } else {
            scriptConfig = scriptConfigRepository.findByConfigKey("DEFAULT").orElse(null);
        }
        if (scriptConfig != null
                && Boolean.TRUE.equals(scriptConfig.getIsActive())
                && scriptConfig.getModelId() != null
                && !scriptConfig.getModelId().isBlank()) {
            try {
                String systemPrompt = SalesPromptCatalog.buildSystemPrompt(
                        mCfg != null ? mCfg.getSalesSystemPromptExtra() : null);
                String userPrompt = SalesPromptCatalog.buildUserPrompt(req, targetSeconds);
                ScriptLlmClient.RawCompletionResult completion = scriptLlmClient.generateRawCompletion(
                        scriptConfig,
                        systemPrompt,
                        userPrompt,
                        req.getProductName(),
                        "vi"
                );
                String jsonObj = scriptLlmClient.extractCleanJsonObject(completion.text());
                if (jsonObj != null) {
                    JsonNode root = scriptLlmClient.readLenientJson(jsonObj);
                    if (root != null && root.path("scenes").isArray() && !root.path("scenes").isEmpty()) {
                        String hook = root.path("hookHeadline").asText("").trim();
                        if (tvcSettings != null) {
                            String aiChar = root.path("characterDesc").asText("").trim();
                            String aiWorld = root.path("worldDesc").asText("").trim();
                            String aiAnchor = root.path("productAnchor").asText("").trim();
                            if (!aiChar.isBlank()) tvcSettings.setCharacterDesc(aiChar);
                            if (!aiWorld.isBlank()) tvcSettings.setWorldDesc(aiWorld);
                            if (!aiAnchor.isBlank()) tvcSettings.setProductAnchor(aiAnchor);
                        }
                        List<SalesSceneDto> parsedScenes = new ArrayList<>();
                        int idx = 1;
                        for (JsonNode s : root.path("scenes")) {
                            if (idx > sceneCount) break;
                            parsedScenes.add(SalesSceneDto.builder()
                                    .sceneNumber(idx)
                                    .title(firstNonBlank(s.path("title").asText("").trim(), "Cảnh " + idx))
                                    .visualPrompt(firstNonBlank(s.path("visualPrompt").asText("").trim(),
                                            "Commercial product scene featuring " + req.getProductName()))
                                    .voiceoverText(s.path("voiceoverText").asText("").trim())
                                    .onScreenText(s.path("onScreenText").asText("").trim())
                                    .cameraDirection(firstNonBlank(s.path("cameraDirection").asText("").trim(), "Medium studio shot"))
                                    .durationSeconds(s.path("durationSeconds").asInt(targetSeconds))
                                    .referenceImages(combinedRefs)
                                    .status("DRAFT")
                                    .progress(0)
                                    .approved(false)
                                    .stillStatus("NONE")
                                    .stillApproved(false)
                                    .qaStatus("PENDING")
                                    .build());
                            idx++;
                        }
                        if (!parsedScenes.isEmpty()) {
                            return new StoryboardSynthesisResult(
                                    !hook.isBlank() ? hook : SalesPromptCatalog.resolveTemplateTitle(req.getTemplateId()),
                                    parsedScenes,
                                    "AI",
                                    "Đã phân tích kịch bản bằng AI"
                            );
                        }
                    }
                }
                List<SalesSceneDto> fallback = SalesPromptCatalog.buildFallbackScenes(req, sceneCount, targetSeconds, combinedRefs);
                return new StoryboardSynthesisResult(
                        SalesPromptCatalog.resolveTemplateTitle(req.getTemplateId()),
                        fallback,
                        "TEMPLATE",
                        "AI phản hồi chưa đúng định dạng JSON chuẩn — đã tạo nháp theo mẫu chuẩn để bạn chỉnh sửa."
                );
            } catch (Exception ex) {
                log.warn("Sales AI storyboard generation fell back to template: {}", ex.getMessage());
                List<SalesSceneDto> fallback = SalesPromptCatalog.buildFallbackScenes(req, sceneCount, targetSeconds, combinedRefs);
                return new StoryboardSynthesisResult(
                        SalesPromptCatalog.resolveTemplateTitle(req.getTemplateId()),
                        fallback,
                        "TEMPLATE",
                        "AI kịch bản tạm thời không khả dụng (" + ex.getMessage() + ") — đã tạo nháp theo mẫu chuẩn để bạn chỉnh sửa."
                );
            }
        }

        List<SalesSceneDto> fallback = SalesPromptCatalog.buildFallbackScenes(req, sceneCount, targetSeconds, combinedRefs);
        return new StoryboardSynthesisResult(
                SalesPromptCatalog.resolveTemplateTitle(req.getTemplateId()),
                fallback,
                "TEMPLATE",
                "Đã tạo Storyboard theo mẫu chuyển đổi chuẩn (bạn có thể chọn Concept & chỉnh từng cảnh trước khi quay)."
        );
    }

    private String buildRenderPrompt(SalesStoryboard entity, SalesSceneDto scene) {
        StringBuilder sb = new StringBuilder();
        String baseVisual = (scene.getVisualPrompt() != null && !scene.getVisualPrompt().isBlank())
                ? scene.getVisualPrompt().trim()
                : ("Commercial video showcasing " + entity.getProductName());

        boolean isStructuredConceptPrompt = baseVisual.contains("PRODUCT REFERENCE LOCK")
                || baseVisual.contains("Shot 1 (");
        sb.append(truncate(baseVisual, 8000));

        if (!isStructuredConceptPrompt) {
            if (scene.getCameraDirection() != null && !scene.getCameraDirection().isBlank()
                    && !baseVisual.toLowerCase(Locale.ROOT).contains("camera:")) {
                sb.append(" Camera: ").append(truncate(scene.getCameraDirection().trim(), 160)).append(".");
            }
            if (scene.getVoiceoverText() != null && !scene.getVoiceoverText().isBlank()
                    && !baseVisual.contains("Native dialogue / lip-sync:")) {
                sb.append(" Voice (")
                        .append(SalesPromptCatalog.resolveVoiceLabel(entity.getVoiceId()))
                        .append("): \"")
                        .append(truncate(scene.getVoiceoverText().trim(), 400))
                        .append("\".");
            }
        }
        String built = truncate(sb.toString(), 8000);
        SalesTvcSettingsDto tvc = readTvcSettings(entity);
        if ("preserve".equalsIgnoreCase(tvc.getLogoMode())) {
            built = SalesPromptCatalog.stripLogoLanguageIfPreserve(built, true);
        }
        return truncate(built, 8000);
    }

    private List<String> buildTvcReferenceList(SalesStoryboard entity, SalesTvcSettingsDto tvc) {
        List<String> out = new ArrayList<>();
        if (tvc != null && !Boolean.FALSE.equals(tvc.getKeepCharacterConsistent())) {
            if (tvc.getHeroImageUrl() != null && !tvc.getHeroImageUrl().isBlank()) out.add(tvc.getHeroImageUrl());
            if (tvc.getRefPackFrontUrl() != null && !tvc.getRefPackFrontUrl().isBlank()) out.add(tvc.getRefPackFrontUrl());
            if (tvc.getRefPackThreeQuarterUrl() != null && !tvc.getRefPackThreeQuarterUrl().isBlank()) out.add(tvc.getRefPackThreeQuarterUrl());
        }
        for (String img : readStringList(entity.getProductImagesJson())) {
            if (out.size() < 6 && !out.contains(img)) out.add(img);
        }
        for (String ctx : readStringList(entity.getContextImagesJson())) {
            if (out.size() < 6 && !out.contains(ctx)) out.add(ctx);
        }
        return out;
    }

    private String resolvePreferredMode(AiModel model, boolean hasRefs) {
        Set<String> supported = extractSupportedModes(model);
        if (hasRefs) {
            if (supported.contains("i2v")) return "i2v";
            if (supported.contains("r2v")) return "r2v";
        }
        if (supported.contains("t2v")) return "t2v";
        if (!supported.isEmpty()) return supported.iterator().next();
        return hasRefs ? "i2v" : "t2v";
    }

    private Set<String> extractSupportedModes(AiModel model) {
        Set<String> out = new LinkedHashSet<>();
        if (model == null) return out;
        if (model.getCapabilities() != null && !model.getCapabilities().isBlank()) {
            try {
                JsonNode node = MAPPER.readTree(model.getCapabilities());
                if (node.path("modes").isArray()) {
                    for (JsonNode m : node.path("modes")) {
                        String code = m.asText("").trim().toLowerCase(Locale.ROOT);
                        if (!code.isBlank()) out.add(code);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        if (model.getCapabilitiesList() != null) {
            model.getCapabilitiesList().forEach(c -> {
                if (c.getCapabilityCode() != null && !c.getCapabilityCode().isBlank()) {
                    out.add(c.getCapabilityCode().trim().toLowerCase(Locale.ROOT));
                }
            });
        }
        return out;
    }

    private boolean mixReadyScenes(SalesStoryboard sb, List<SalesSceneDto> scenes) {
        Map<String, Object> trackMap = readMap(sb.getMusicTrackJson());
        String musicUrl = extractMusicField(trackMap, "url");
        if (musicUrl == null) {
            return false;
        }
        double bgmVolume = resolveEffectiveBgmVolume(sb.getBgmVolume());
        if (bgmVolume < 0.005 || !ffmpegMediaService.isAvailable()) {
            return false;
        }
        String trackId = extractMusicField(trackMap, "id");
        boolean changed = false;

        for (SalesSceneDto sc : scenes) {
            if (!"COMPLETED".equalsIgnoreCase(sc.getStatus())) {
                continue;
            }
            if (Boolean.TRUE.equals(sc.getMusicMixed())
                    || (sc.getMusicMixError() != null && !sc.getMusicMixError().isBlank())) {
                continue;
            }
            String rawUrl = firstNonBlank(sc.getRawOutputUrl(), sc.getOutputUrl());
            if (rawUrl == null) {
                continue;
            }
            String key = sb.getStoryboardUuid() + ":" + sc.getSceneNumber();
            if (!inFlightMixKeys.add(key)) {
                continue;
            }
            try {
                sc.setRawOutputUrl(rawUrl);
                FfmpegMediaService.MixOutcome outcome = ffmpegMediaService.mixBackgroundMusic(
                        rawUrl,
                        musicUrl,
                        trackId,
                        bgmVolume,
                        sb.getStoryboardUuid() + "_s" + sc.getSceneNumber()
                );
                if (outcome.success()) {
                    sc.setOutputUrl(outcome.outputUrl());
                    sc.setMusicMixed(true);
                    sc.setMusicMixError(null);
                } else {
                    sc.setOutputUrl(rawUrl);
                    sc.setMusicMixed(false);
                    sc.setMusicMixError(outcome.errorMessage());
                }
                changed = true;
            } finally {
                inFlightMixKeys.remove(key);
            }
        }
        return changed;
    }

    private double resolveEffectiveBgmVolume(Double requested) {
        if (requested == null || Double.isNaN(requested) || Double.isInfinite(requested)) {
            return 0.20;
        }
        return Math.max(0.0, Math.min(1.0, requested));
    }

    private String extractMusicField(Map<String, Object> trackMap, String key) {
        if (trackMap == null || trackMap.isEmpty()) {
            return null;
        }
        Object raw = trackMap.get(key);
        return raw != null ? trimToNull(String.valueOf(raw)) : null;
    }

    private boolean mergeJobStatusIntoScenes(List<SalesSceneDto> scenes, Map<String, AiJob> jobByUuid) {
        boolean changed = false;
        for (SalesSceneDto sc : scenes) {
            if (sc.getVideoJobUuid() != null) {
                AiJob job = jobByUuid.get(sc.getVideoJobUuid());
                if (job != null) {
                    String currentRaw = firstNonBlank(sc.getRawOutputUrl(), sc.getOutputUrl());
                    boolean jobOutputChanged = !Objects.equals(currentRaw, job.getOutputMediaUrl());
                    if (!Objects.equals(sc.getStatus(), job.getStatus())
                            || !Objects.equals(sc.getProgress(), job.getProgress())
                            || jobOutputChanged
                            || !Objects.equals(sc.getErrorMessage(), job.getErrorMessage())) {
                        sc.setStatus(job.getStatus());
                        sc.setProgress(job.getProgress());
                        sc.setRawOutputUrl(job.getOutputMediaUrl());
                        if (jobOutputChanged || !"COMPLETED".equalsIgnoreCase(job.getStatus())) {
                            sc.setOutputUrl(job.getOutputMediaUrl());
                            sc.setMusicMixed(false);
                            sc.setMusicMixError(null);
                        } else if (!Boolean.TRUE.equals(sc.getMusicMixed())) {
                            sc.setOutputUrl(job.getOutputMediaUrl());
                        }
                        sc.setErrorMessage("FAILED".equalsIgnoreCase(job.getStatus())
                                ? PublicErrorMessages.GENERATION_FAILED
                                : null);
                        if (job.getCostCredits() != null) {
                            sc.setCostCredits(job.getCostCredits());
                        }
                        changed = true;
                    }
                }
            }

            if (sc.getStillJobUuid() != null) {
                AiJob stillJob = jobByUuid.get(sc.getStillJobUuid());
                if (stillJob != null) {
                    if (!Objects.equals(sc.getStillStatus(), stillJob.getStatus())
                            || !Objects.equals(sc.getStillImageUrl(), stillJob.getOutputMediaUrl())) {
                        sc.setStillStatus(stillJob.getStatus());
                        if (stillJob.getOutputMediaUrl() != null && !stillJob.getOutputMediaUrl().isBlank()) {
                            sc.setStillImageUrl(stillJob.getOutputMediaUrl());
                        }
                        if ("FAILED".equalsIgnoreCase(stillJob.getStatus()) && stillJob.getErrorMessage() != null) {
                            sc.setErrorMessage(PublicErrorMessages.GENERATION_FAILED);
                        }
                        changed = true;
                    }
                }
            }
        }
        return changed;
    }

    private boolean syncTvcJobStatus(SalesTvcSettingsDto tvc, Map<String, AiJob> jobByUuid) {
        if (tvc == null || tvc.getHeroJobUuid() == null) return false;
        AiJob heroJob = jobByUuid.get(tvc.getHeroJobUuid());
        if (heroJob != null && "COMPLETED".equalsIgnoreCase(heroJob.getStatus())
                && heroJob.getOutputMediaUrl() != null
                && !Objects.equals(tvc.getHeroImageUrl(), heroJob.getOutputMediaUrl())) {
            tvc.setHeroImageUrl(heroJob.getOutputMediaUrl());
            return true;
        }
        return false;
    }

    private Map<String, AiJob> fetchJobsMap(User user, List<SalesSceneDto> scenes) {
        List<String> uuids = new ArrayList<>();
        for (SalesSceneDto sc : scenes) {
            if (sc.getVideoJobUuid() != null && !sc.getVideoJobUuid().isBlank()) uuids.add(sc.getVideoJobUuid());
            if (sc.getStillJobUuid() != null && !sc.getStillJobUuid().isBlank()) uuids.add(sc.getStillJobUuid());
        }
        if (uuids.isEmpty()) return Collections.emptyMap();
        Map<String, AiJob> map = new HashMap<>();
        for (AiJob j : aiJobRepository.findByJobUuidInAndUserId(uuids, user.getId())) {
            map.put(j.getJobUuid(), j);
        }
        return map;
    }

    private String deriveOverallStatus(List<SalesSceneDto> scenes) {
        if (scenes == null || scenes.isEmpty()) return "DRAFT";
        boolean anyProcessing = false;
        boolean anyCompleted = false;
        boolean anyFailed = false;
        boolean anyDraft = false;

        for (SalesSceneDto sc : scenes) {
            String st = sc.getStatus() != null ? sc.getStatus().toUpperCase(Locale.ROOT) : "DRAFT";
            switch (st) {
                case "COMPLETED" -> anyCompleted = true;
                case "PROCESSING", "QUEUED", "PENDING" -> anyProcessing = true;
                case "FAILED" -> anyFailed = true;
                default -> anyDraft = true;
            }
        }

        if (anyProcessing) return "RENDERING";
        if (anyCompleted && !anyFailed && !anyDraft) return "COMPLETED";
        if (anyFailed && !anyCompleted && !anyDraft) return "FAILED";
        if (anyCompleted || anyFailed) return "PARTIAL";
        return "DRAFT";
    }

    private SalesStoryboardResponse mapToResponse(
            SalesStoryboard sb,
            BigDecimal availableBalance,
            Map<String, AiJob> jobByUuid
    ) {
        List<SalesSceneDto> scenes = readScenes(sb.getScenesJson());
        mergeJobStatusIntoScenes(scenes, jobByUuid);
        SalesTvcSettingsDto tvcSettings = readTvcSettings(sb);
        List<SalesConceptDto> concepts = readConcepts(sb);
        if ("preserve".equalsIgnoreCase(tvcSettings.getLogoMode())) {
            sanitizePreservePrompts(scenes, concepts);
        }

        return SalesStoryboardResponse.builder()
                .id(sb.getId())
                .storyboardUuid(sb.getStoryboardUuid())
                .projectId(sb.getProjectId())
                .projectName(sb.getProjectName())
                .productName(sb.getProductName())
                .productUrl(sb.getProductUrl())
                .productImages(readStringList(sb.getProductImagesJson()))
                .contextImages(readStringList(sb.getContextImagesJson()))
                .sellingPrice(sb.getSellingPrice())
                .originalPrice(sb.getOriginalPrice())
                .uspText(sb.getUspText())
                .scriptStyle(sb.getScriptStyle())
                .templateId(sb.getTemplateId())
                .templateTitle(sb.getTemplateTitle())
                .sceneCount(sb.getSceneCount())
                .voiceId(sb.getVoiceId())
                .musicTrack(readMap(sb.getMusicTrackJson()))
                .bgmVolume(resolveEffectiveBgmVolume(sb.getBgmVolume()))
                .finalVideoUrl(sb.getFinalVideoUrl())
                .finalVideoError(sb.getFinalVideoError())
                .ffmpegAvailable(ffmpegMediaService.isAvailable())
                .videoModelId(sb.getVideoModelId())
                .videoModelName(sb.getVideoModelName())
                .duration(sb.getDuration())
                .resolution(sb.getResolution())
                .aspectRatio(sb.getAspectRatio())
                .hookHeadline(sb.getHookHeadline())
                .generatedBy(sb.getGeneratedBy())
                .aiNote(sb.getAiNote())
                .scenes(scenes)
                .estimatedCost(sb.getEstimatedCost())
                .availableBalance(availableBalance)
                .status(sb.getStatus())
                .currentStep(firstNonBlank(sb.getCurrentStep(), inferStepForLegacy(sb, scenes)))
                .selectedConceptId(firstNonBlank(sb.getSelectedConceptId(), concepts.isEmpty() ? null : concepts.get(0).getId()))
                .concepts(concepts)
                .tvcSettings(tvcSettings)
                .createdAt(sb.getCreatedAt())
                .updatedAt(sb.getUpdatedAt())
                .build();
    }

    private String inferStepForLegacy(SalesStoryboard sb, List<SalesSceneDto> scenes) {
        if (sb.getFinalVideoUrl() != null && !sb.getFinalVideoUrl().isBlank()) return "done";
        String st = sb.getStatus() != null ? sb.getStatus().toUpperCase(Locale.ROOT) : "DRAFT";
        if ("COMPLETED".equals(st)) return "qa";
        if ("RENDERING".equals(st) || "PARTIAL".equals(st) || "FAILED".equals(st)) return "render";
        return "concept";
    }

    private List<SalesConceptDto> ensureConcepts(SalesStoryboard sb) {
        List<SalesConceptDto> existing = readConceptsRaw(sb.getConceptsJson());
        if (!existing.isEmpty()) return existing;
        CreateSalesStoryboardRequest req = toCreationRequest(sb);
        List<SalesSceneDto> baseScenes = readScenes(sb.getScenesJson());
        int targetSeconds = parseSeconds(sb.getDuration(), 10);
        List<String> combinedRefs = combineRefs(
                readStringList(sb.getProductImagesJson()),
                readStringList(sb.getContextImagesJson())
        );
        return SalesPromptCatalog.buildConceptVariants(req, baseScenes, readTvcSettings(sb), targetSeconds, combinedRefs);
    }

    private List<SalesConceptDto> readConcepts(SalesStoryboard sb) {
        List<SalesConceptDto> existing = readConceptsRaw(sb.getConceptsJson());
        if (!existing.isEmpty()) return existing;
        return ensureConcepts(sb);
    }

    private void sanitizePreservePrompts(List<SalesSceneDto> scenes, List<SalesConceptDto> concepts) {
        if (scenes != null) {
            for (SalesSceneDto sc : scenes) {
                if (sc.getVisualPrompt() != null) {
                    sc.setVisualPrompt(SalesPromptCatalog.stripLogoLanguageIfPreserve(sc.getVisualPrompt(), true));
                }
                if (sc.getStillPrompt() != null) {
                    sc.setStillPrompt(SalesPromptCatalog.stripLogoLanguageIfPreserve(sc.getStillPrompt(), true));
                }
            }
        }
        if (concepts != null) {
            for (SalesConceptDto c : concepts) {
                if (c.getConceptPromptPreview() != null) {
                    c.setConceptPromptPreview(SalesPromptCatalog.stripLogoLanguageIfPreserve(c.getConceptPromptPreview(), true));
                }
                if (c.getScenes() != null) {
                    for (SalesSceneDto cs : c.getScenes()) {
                        if (cs.getVisualPrompt() != null) {
                            cs.setVisualPrompt(SalesPromptCatalog.stripLogoLanguageIfPreserve(cs.getVisualPrompt(), true));
                        }
                        if (cs.getStillPrompt() != null) {
                            cs.setStillPrompt(SalesPromptCatalog.stripLogoLanguageIfPreserve(cs.getStillPrompt(), true));
                        }
                    }
                }
            }
        }
    }

    private SalesTvcSettingsDto readTvcSettings(SalesStoryboard sb) {
        SalesTvcSettingsDto parsed = readJsonOrDefault(sb.getTvcSettingsJson(), SalesTvcSettingsDto.class, null);
        return SalesPromptCatalog.mergeTvcDefaults(parsed, sb);
    }

    private CreateSalesStoryboardRequest toCreationRequest(SalesStoryboard sb) {
        SalesTvcSettingsDto tvc = readJsonOrDefault(sb.getTvcSettingsJson(), SalesTvcSettingsDto.class, null);
        return CreateSalesStoryboardRequest.builder()
                .projectId(sb.getProjectId())
                .productName(sb.getProductName())
                .productUrl(sb.getProductUrl())
                .productImages(readStringList(sb.getProductImagesJson()))
                .contextImages(readStringList(sb.getContextImagesJson()))
                .sellingPrice(sb.getSellingPrice())
                .originalPrice(sb.getOriginalPrice())
                .uspText(sb.getUspText())
                .ctaText(tvc != null ? tvc.getCtaText() : null)
                .scriptStyle(sb.getScriptStyle())
                .templateId(sb.getTemplateId())
                .sceneCount(sb.getSceneCount())
                .voiceId(sb.getVoiceId())
                .modelId(sb.getVideoModelId())
                .duration(sb.getDuration())
                .resolution(sb.getResolution())
                .aspectRatio(sb.getAspectRatio())
                .build();
    }

    private SalesSceneDto copyScene(SalesSceneDto src) {
        return SalesSceneDto.builder()
                .sceneNumber(src.getSceneNumber())
                .title(src.getTitle())
                .visualPrompt(src.getVisualPrompt())
                .stillPrompt(src.getStillPrompt())
                .voiceoverText(src.getVoiceoverText())
                .onScreenText(src.getOnScreenText())
                .cameraDirection(src.getCameraDirection())
                .durationSeconds(src.getDurationSeconds())
                .referenceImages(src.getReferenceImages() != null ? new ArrayList<>(src.getReferenceImages()) : null)
                .status(firstNonBlank(src.getStatus(), "DRAFT"))
                .progress(src.getProgress() != null ? src.getProgress() : 0)
                .approved(Boolean.TRUE.equals(src.getApproved()))
                .stillStatus(firstNonBlank(src.getStillStatus(), "NONE"))
                .stillApproved(Boolean.TRUE.equals(src.getStillApproved()))
                .qaStatus(firstNonBlank(src.getQaStatus(), "PENDING"))
                .build();
    }

    private String joinVoiceoverScript(List<SalesSceneDto> scenes) {
        if (scenes == null || scenes.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (SalesSceneDto sc : scenes) {
            if (sc.getVoiceoverText() != null && !sc.getVoiceoverText().isBlank()) {
                if (!sb.isEmpty()) sb.append("\n");
                sb.append(sc.getVoiceoverText().trim());
            }
        }
        return sb.toString();
    }

    private BigDecimal fetchAvailableBalance(User user) {
        try {
            WalletResponse wallet = walletService.getWalletResponse(user);
            return wallet != null && wallet.getAvailable() != null
                    ? wallet.getAvailable()
                    : BigDecimal.ZERO;
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    private SalesDraftDto defaultDraft() {
        return SalesDraftDto.builder()
                .sourceTab("upload")
                .productImages(Collections.emptyList())
                .contextImages(Collections.emptyList())
                .scriptStyle("ugc-review")
                .templateId("hook-sp-benefit-cta")
                .sceneCount(1)
                .voiceId("nu-mien-bac")
                .bgmVolume(0.20)
                .build();
    }

    private String detectPlatform(String lowerUrl) {
        if (lowerUrl.contains("shopee.")) return "Shopee";
        if (lowerUrl.contains("tiktok.")) return "TikTok Shop";
        if (lowerUrl.contains("lazada.")) return "Lazada";
        if (lowerUrl.contains("tiki.")) return "Tiki";
        return "Web";
    }

    private String stripTrackingParams(String url) {
        int qIdx = url.indexOf('?');
        return qIdx > 0 ? url.substring(0, qIdx) : url;
    }

    private String extractTitleFromUrlSlug(String url) {
        try {
            URI uri = URI.create(url);
            String path = uri.getPath();
            if (path == null || path.isBlank()) return "";
            String[] segments = Arrays.stream(path.split("/"))
                    .filter(s -> s != null && !s.isBlank())
                    .toArray(String[]::new);
            if (segments.length == 0) return "";
            String last = URLDecoder.decode(segments[segments.length - 1], StandardCharsets.UTF_8);
            last = last.replaceFirst("-i\\.\\d+\\.\\d+.*$", "")
                    .replaceAll("[-_]+", " ")
                    .replaceAll("\\s+", " ")
                    .trim();
            return last.length() > 140 ? last.substring(0, 140) : last;
        } catch (Exception e) {
            return "";
        }
    }

    private boolean isSafePublicHost(String host) {
        if (host == null || host.isBlank()) return false;
        String lower = host.toLowerCase(Locale.ROOT);
        if (lower.equals("localhost") || lower.endsWith(".local")) return false;
        try {
            InetAddress addr = InetAddress.getByName(host);
            return !addr.isAnyLocalAddress()
                    && !addr.isLoopbackAddress()
                    && !addr.isLinkLocalAddress()
                    && !addr.isSiteLocalAddress();
        } catch (Exception e) {
            return false;
        }
    }

    private String fetchPublicPageSnippet(URI uri) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2500);
        factory.setReadTimeout(2500);
        RestTemplate rt = new RestTemplate(factory);
        HttpHeaders headers = new HttpHeaders();
        headers.set("User-Agent", "Mozilla/5.0 (compatible; LeoNixPreview/1.0)");
        ResponseEntity<String> resp = rt.exchange(uri, HttpMethod.GET, new HttpEntity<>(headers), String.class);
        return resp.getBody();
    }

    private String extractMetaContent(Pattern pattern, String html) {
        Matcher m = pattern.matcher(html);
        if (!m.find()) return null;
        return m.group(1).replaceAll("\\s+", " ").trim();
    }

    private int parseSeconds(String rawDuration, int fallback) {
        if (rawDuration == null || rawDuration.isBlank()) return fallback;
        String digits = rawDuration.replaceAll("[^0-9]", "");
        if (digits.isBlank()) return fallback;
        try {
            int parsed = Integer.parseInt(digits);
            return parsed > 0 ? parsed : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private List<String> cleanStringList(List<String> input, int maxItems) {
        if (input == null || input.isEmpty()) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        for (String item : input) {
            if (item == null) continue;
            String clean = item.trim();
            if (!clean.isBlank() && !out.contains(clean)) {
                out.add(clean);
                if (out.size() >= maxItems) break;
            }
        }
        return out;
    }

    private List<String> combineRefs(List<String> primary, List<String> secondary) {
        List<String> out = new ArrayList<>();
        if (primary != null) out.addAll(primary);
        if (secondary != null) {
            for (String s : secondary) {
                if (out.size() < 6 && !out.contains(s)) out.add(s);
            }
        }
        return out;
    }

    private List<String> filterDispatchableRefs(List<String> refs) {
        if (refs == null || refs.isEmpty()) return Collections.emptyList();
        return refs.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(url -> !url.isBlank() && !url.toLowerCase(Locale.ROOT).startsWith("data:"))
                .toList();
    }

    private List<SalesSceneDto> readScenes(String json) {
        if (json == null || json.isBlank()) return new ArrayList<>();
        try {
            return MAPPER.readValue(json, new TypeReference<List<SalesSceneDto>>() {});
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private List<SalesConceptDto> readConceptsRaw(String json) {
        if (json == null || json.isBlank()) return Collections.emptyList();
        try {
            return MAPPER.readValue(json, new TypeReference<List<SalesConceptDto>>() {});
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) return Collections.emptyList();
        try {
            return MAPPER.readValue(json, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private Map<String, Object> readMap(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return MAPPER.readValue(json, new TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            return null;
        }
    }

    private <T> T readJsonOrDefault(String json, Class<T> clazz, T fallback) {
        if (json == null || json.isBlank()) return fallback;
        try {
            return MAPPER.readValue(json, clazz);
        } catch (Exception e) {
            return fallback;
        }
    }

    private String writeJson(Object obj, String fallback) {
        try {
            return MAPPER.writeValueAsString(obj);
        } catch (Exception e) {
            return fallback;
        }
    }

    private String trimToNull(String val) {
        if (val == null) return null;
        String trimmed = val.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) return c.trim();
        }
        return null;
    }

    private String truncate(String val, int max) {
        if (val == null) return null;
        return val.length() <= max ? val : val.substring(0, max);
    }

    private record StoryboardSynthesisResult(
            String hookHeadline,
            List<SalesSceneDto> scenes,
            String generatedBy,
            String aiNote
    ) {
    }
}
