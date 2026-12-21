package com.example.myapp.features.script;

import com.example.myapp.exception.PublicErrorMessages;
import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.gateway.*;
import com.example.myapp.features.requestaudit.RequestAuditService;
import com.example.myapp.features.script.dto.*;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ScriptServiceImpl implements ScriptService {

    private final ScriptConfigRepository scriptConfigRepository;
    private final ScriptHistoryRepository scriptHistoryRepository;
    private final AiModelRepository aiModelRepository;
    private final AiUpstreamEndpointRepository aiUpstreamEndpointRepository;
    private final WalletService walletService;
    private final ScriptLlmClient scriptLlmClient;
    private final RequestAuditService requestAuditService;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    @Transactional
    public PublicScriptConfigResponse getPublicConfig() {
        ScriptConfig config = getOrCreateConfigEntity();
        List<ScriptStyleDto> publicStyles = ScriptStyleCatalog.parseStylesOrDefault(config.getStylePromptsJson())
                .stream()
                .map(style -> ScriptStyleDto.builder()
                        .id(style.getId())
                        .label(style.getLabel())
                        .labelEn(style.getLabelEn())
                        .description(style.getDescription())
                        .build())
                .toList();

        return PublicScriptConfigResponse.builder()
                .modelId(config.getModelId())
                .costCredits(config.getCostCredits())
                .isActive(config.getIsActive())
                .styles(publicStyles)
                .build();
    }

    @Override
    @Transactional
    public ScriptHistoryResponse generateScript(User user, ScriptGenerateRequest request) {
        String cleanStory = request.getStory() != null ? request.getStory().trim() : "";
        if (cleanStory.length() < 10) {
            throw new IllegalArgumentException("Hãy nhập câu chuyện, ít nhất 10 ký tự hoặc một câu ngắn.");
        }

        ScriptConfig config = getOrCreateConfigEntity();
        if (!Boolean.TRUE.equals(config.getIsActive())) {
            throw new IllegalArgumentException("Tính năng Sáng tạo kịch bản đang tạm bảo trì bởi Quản trị viên.");
        }

        AiModel configuredModel = aiModelRepository.findById(config.getModelId()).orElse(null);
        String resolvedProvider = configuredModel != null ? configuredModel.getProvider() : config.getProvider();

        String language = "en".equalsIgnoreCase(request.getLanguage()) ? "en" : "vi";
        List<ScriptStyleDto> configuredStyles = ScriptStyleCatalog.parseStylesOrDefault(config.getStylePromptsJson());
        ScriptStyleCatalog.ResolvedStyle resolvedStyle = ScriptStyleCatalog.resolveStyle(
                configuredStyles,
                request.getNarrationStyle(),
                request.getNarrationStylePrompt()
        );
        String fullSystemPrompt = ScriptStyleCatalog.buildFullSystemPrompt(
                config.getBaseSystemPrompt(),
                resolvedStyle.directive(),
                language
        );

        String requestUuid = "scr_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String requestEndpoint = RequestAuditService.resolveCurrentRequestEndpoint();
        BigDecimal cost = config.getCostCredits() != null ? config.getCostCredits() : BigDecimal.ZERO;

        Map<String, Object> scriptParams = new LinkedHashMap<>();
        scriptParams.put("modelId", config.getModelId());
        scriptParams.put("provider", resolvedProvider);
        scriptParams.put("narrationStyle", resolvedStyle.id());
        scriptParams.put("narrationStyleLabel", resolvedStyle.label());
        scriptParams.put("language", language);
        scriptParams.put("temperature", config.getTemperature());
        scriptParams.put("maxTokens", config.getMaxTokens());
        if ("custom".equals(resolvedStyle.id()) && request.getNarrationStylePrompt() != null
                && !request.getNarrationStylePrompt().isBlank()) {
            scriptParams.put("customStylePrompt", request.getNarrationStylePrompt().trim());
        }
        scriptParams.put("story", cleanStory);
        String requestParamsJson = RequestAuditService.toJson(scriptParams);

        if (cost.compareTo(BigDecimal.ZERO) > 0) {
            try {
                walletService.reserveCredits(user, cost, requestUuid);
            } catch (RuntimeException ex) {
                requestAuditService.recordError(
                        requestUuid,
                        user.getEmail(),
                        config.getModelId(),
                        "SCRIPT",
                        "RESERVATION",
                        ex.getMessage()
                );
                throw new IllegalArgumentException(ex.getMessage(), ex);
            }
        }

        LocalDateTime startedAt = LocalDateTime.now();
        ScriptHistory history = scriptHistoryRepository.save(ScriptHistory.builder()
                .requestUuid(requestUuid)
                .user(user)
                .userEmail(user.getEmail())
                .story(cleanStory)
                .narrationStyle(resolvedStyle.id())
                .narrationStyleLabel(resolvedStyle.label())
                .customStylePrompt("custom".equals(resolvedStyle.id()) && request.getNarrationStylePrompt() != null
                        ? request.getNarrationStylePrompt().trim()
                        : null)
                .language(language)
                .modelId(config.getModelId())
                .provider(resolvedProvider)
                .resolvedSystemPrompt(fullSystemPrompt)
                .costCredits(cost)
                .refunded(false)
                .status("PROCESSING")
                .createdAt(startedAt)
                .build());

        try {
            ScriptLlmClient.LlmGenerationResult result = scriptLlmClient.generate(
                    config,
                    fullSystemPrompt,
                    cleanStory,
                    language
            );

            LocalDateTime finishedAt = LocalDateTime.now();
            long durationMs = Math.max(1L, Duration.between(startedAt, finishedAt).toMillis());
            int words = countWords(result.script());

            history.setGeneratedTitle(result.title());
            history.setGeneratedScript(result.script());
            history.setWordCount(words);
            history.setSourcesJson(serializeSources(result.sources()));
            history.setStatus("COMPLETED");
            history.setDurationMs(durationMs);
            history.setFinishedAt(finishedAt);
            history = scriptHistoryRepository.save(history);

            if (cost.compareTo(BigDecimal.ZERO) > 0) {
                walletService.settleCredits(user, cost, requestUuid);
            }

            requestAuditService.recordScriptSuccess(
                    requestUuid,
                    user.getEmail(),
                    config.getModelId(),
                    resolvedStyle.id(),
                    result.httpMethod(),
                    requestEndpoint,
                    result.upstreamName() != null ? result.upstreamName() : resolvedProvider,
                    result.endpointUrl(),
                    requestParamsJson,
                    result.renderedRequestBody(),
                    result.apiKeyMasked(),
                    result.rawEnvelope(),
                    durationMs,
                    cost,
                    startedAt,
                    finishedAt
            );

            Wallet wallet = walletService.getOrCreateWallet(user);
            log.info("Script generated successfully: requestUuid={}, user={}, model={}, style={}, words={}, durationMs={}",
                    requestUuid, user.getEmail(), config.getModelId(), resolvedStyle.id(), words, durationMs);
            return mapToHistoryResponse(history, false, wallet.getAvailable());

        } catch (RuntimeException ex) {
            LocalDateTime finishedAt = LocalDateTime.now();
            long durationMs = Math.max(1L, Duration.between(startedAt, finishedAt).toMillis());
            boolean didRefund = false;
            if (cost.compareTo(BigDecimal.ZERO) > 0) {
                walletService.refundCredits(user, cost, requestUuid);
                didRefund = true;
            }

            history.setStatus("FAILED");
            history.setRefunded(didRefund);
            history.setErrorMessage(ex.getMessage());
            history.setDurationMs(durationMs);
            history.setFinishedAt(finishedAt);
            history = scriptHistoryRepository.save(history);

            requestAuditService.recordErrorDetails(
                    requestUuid,
                    user.getEmail(),
                    config.getModelId(),
                    "SCRIPT",
                    "DISPATCH",
                    ex.getMessage(),
                    requestParamsJson,
                    "narrationStyle=" + resolvedStyle.id() + ", language=" + language,
                    null,
                    null,
                    resolvedProvider
            );

            Wallet wallet = walletService.getOrCreateWallet(user);
            log.warn("Script generation failed (refunded={}): requestUuid={}, error={}",
                    didRefund, requestUuid, ex.getMessage());
            return mapToHistoryResponse(history, false, wallet.getAvailable());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScriptHistoryResponse> getUserHistory(User user, int limit) {
        int size = (limit > 0 && limit <= 100) ? limit : 20;
        return scriptHistoryRepository.findByUserIdOrderByCreatedAtDesc(user.getId(), PageRequest.of(0, size))
                .stream()
                .map(h -> mapToHistoryResponse(h, false, null))
                .toList();
    }

    @Override
    @Transactional
    public ScriptHistoryResponse updateUserScript(User user, String requestUuid, ScriptUpdateRequest request) {
        ScriptHistory history = scriptHistoryRepository.findByRequestUuidAndUserId(requestUuid, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("ScriptHistory", "requestUuid", requestUuid));

        if (request.getTitle() != null) {
            history.setGeneratedTitle(request.getTitle().trim());
        }
        if (request.getScript() != null) {
            String normalized = request.getScript().trim();
            history.setGeneratedScript(normalized);
            history.setWordCount(countWords(normalized));
        }

        ScriptHistory saved = scriptHistoryRepository.save(history);
        return mapToHistoryResponse(saved, false, null);
    }

    @Override
    @Transactional
    public void deleteUserHistory(User user, String requestUuid) {
        ScriptHistory history = scriptHistoryRepository.findByRequestUuidAndUserId(requestUuid, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("ScriptHistory", "requestUuid", requestUuid));
        scriptHistoryRepository.delete(history);
    }

    @Override
    @Transactional
    public AdminScriptConfigResponse getAdminConfig() {
        ScriptConfig config = getOrCreateConfigEntity();
        return mapToAdminConfigResponse(config);
    }

    @Override
    @Transactional
    public AdminScriptConfigResponse updateAdminConfig(AdminScriptConfigRequest request) {
        String requestedModelId = request.getModelId() != null ? request.getModelId().trim() : "";
        AiModel existingModel = aiModelRepository.findById(requestedModelId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Model '" + requestedModelId + "' không tồn tại trong danh mục AI Models. Vui lòng tạo/chọn model tại AI Models hoặc AI Gateway trước."));

        ScriptConfig config = getOrCreateConfigEntity();
        config.setModelId(existingModel.getId());
        config.setProvider(existingModel.getProvider());

        if (request.getCostCredits() != null) {
            config.setCostCredits(request.getCostCredits());
        }
        if (request.getTemperature() != null) {
            config.setTemperature(request.getTemperature());
        }
        if (request.getMaxTokens() != null) {
            config.setMaxTokens(request.getMaxTokens());
        }
        if (request.getTimeoutMs() != null) {
            config.setTimeoutMs(request.getTimeoutMs());
        }
        if (request.getBaseSystemPrompt() != null) {
            config.setBaseSystemPrompt(request.getBaseSystemPrompt());
        }
        if (request.getStylePrompts() != null && !request.getStylePrompts().isEmpty()) {
            config.setStylePromptsJson(ScriptStyleCatalog.serializeStyles(request.getStylePrompts()));
        }
        if (request.getIsActive() != null) {
            config.setIsActive(request.getIsActive());
        }

        ScriptConfig saved = scriptConfigRepository.save(config);
        log.info("Updated ScriptConfig to existing AiModel '{}': costCredits={}, active={}",
                saved.getModelId(), saved.getCostCredits(), saved.getIsActive());
        return mapToAdminConfigResponse(saved);
    }

    @Override
    @Transactional
    public ScriptHistoryResponse testAdminConfig(User admin, ScriptGenerateRequest request) {
        ScriptConfig config = getOrCreateConfigEntity();
        String story = request.getStory() != null && !request.getStory().isBlank()
                ? request.getStory().trim()
                : "Tại sao người trưởng thành thường chọn im lặng thay vì tranh cãi?";
        String language = "en".equalsIgnoreCase(request.getLanguage()) ? "en" : "vi";
        List<ScriptStyleDto> styles = ScriptStyleCatalog.parseStylesOrDefault(config.getStylePromptsJson());
        ScriptStyleCatalog.ResolvedStyle style = ScriptStyleCatalog.resolveStyle(
                styles,
                request.getNarrationStyle() != null && !request.getNarrationStyle().isBlank()
                        ? request.getNarrationStyle()
                        : "mature-truth",
                request.getNarrationStylePrompt()
        );
        String systemPrompt = ScriptStyleCatalog.buildFullSystemPrompt(
                config.getBaseSystemPrompt(),
                style.directive(),
                language
        );

        long startMs = System.currentTimeMillis();
        ScriptLlmClient.LlmGenerationResult result = scriptLlmClient.generate(config, systemPrompt, story, language);
        long elapsedMs = Math.max(1L, System.currentTimeMillis() - startMs);

        return ScriptHistoryResponse.builder()
                .requestUuid("test_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12))
                .userEmail(admin.getEmail())
                .story(story)
                .narrationStyle(style.id())
                .narrationStyleLabel(style.label())
                .language(language)
                .modelId(config.getModelId())
                .provider(result.upstreamName() != null ? result.upstreamName() : config.getProvider())
                .resolvedSystemPrompt(systemPrompt)
                .title(result.title())
                .script(result.script())
                .wordCount(countWords(result.script()))
                .sources(result.sources())
                .costCredits(BigDecimal.ZERO)
                .refunded(false)
                .status("COMPLETED")
                .durationMs(elapsedMs)
                .createdAt(LocalDateTime.now())
                .finishedAt(LocalDateTime.now())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public AdminScriptHistoryPageResponse getAdminHistory(
            String query,
            String status,
            String narrationStyle,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = (size > 0 && size <= 100) ? size : 30;
        Page<ScriptHistory> resultPage = scriptHistoryRepository.searchAdminHistory(
                query,
                status,
                narrationStyle,
                PageRequest.of(safePage, safeSize)
        );

        List<ScriptHistoryResponse> items = resultPage.getContent().stream()
                .map(h -> mapToHistoryResponse(h, true, null))
                .toList();

        return AdminScriptHistoryPageResponse.builder()
                .items(items)
                .totalItems(resultPage.getTotalElements())
                .totalPages(resultPage.getTotalPages())
                .page(safePage)
                .size(safeSize)
                .totalRequests(scriptHistoryRepository.count())
                .completedCount(scriptHistoryRepository.countByStatus("COMPLETED"))
                .failedCount(scriptHistoryRepository.countByStatus("FAILED"))
                .totalRevenueCredits(scriptHistoryRepository.sumCompletedRevenue())
                .build();
    }

    public ScriptConfig getOrCreateConfigEntity() {
        return scriptConfigRepository.findByConfigKey(ScriptConfig.DEFAULT_KEY)
                .orElseGet(() -> {
                    AiModel fallbackModel = aiModelRepository.findByServiceTypeAndIsActiveTrueOrderByDisplayOrderAsc("SCRIPT")
                            .stream()
                            .findFirst()
                            .or(() -> aiModelRepository.findByIsActiveTrueOrderByDisplayOrderAsc().stream().findFirst())
                            .orElse(null);

                    String defaultModelId = fallbackModel != null ? fallbackModel.getId() : "google/gemini-2.5-flash";
                    String defaultProvider = fallbackModel != null ? fallbackModel.getProvider() : "google";

                    return scriptConfigRepository.save(ScriptConfig.builder()
                            .configKey(ScriptConfig.DEFAULT_KEY)
                            .modelId(defaultModelId)
                            .provider(defaultProvider)
                            .endpointUrl("gateway://dispatch")
                            .costCredits(new BigDecimal("2000.00"))
                            .temperature(0.75)
                            .maxTokens(4096)
                            .timeoutMs(60000)
                            .baseSystemPrompt(ScriptStyleCatalog.DEFAULT_BASE_SYSTEM_PROMPT)
                            .stylePromptsJson(ScriptStyleCatalog.defaultStylesJson())
                            .isActive(true)
                            .build());
                });
    }

    private AdminScriptConfigResponse mapToAdminConfigResponse(ScriptConfig config) {
        AiModel model = config.getModelId() != null
                ? aiModelRepository.findById(config.getModelId()).orElse(null)
                : null;
        AiCapability cap = model != null ? scriptLlmClient.resolveCapabilityForScript(model) : null;
        AiDispatchGroup dg = cap != null ? cap.getDispatchGroup() : null;
        int activeUpstreams = dg != null
                ? aiUpstreamEndpointRepository.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(dg.getId()).size()
                : 0;

        return AdminScriptConfigResponse.builder()
                .id(config.getId())
                .configKey(config.getConfigKey())
                .modelId(config.getModelId())
                .modelName(model != null ? model.getName() : null)
                .provider(model != null ? model.getProvider() : config.getProvider())
                .serviceType(model != null ? model.getServiceType() : null)
                .dispatchGroupId(dg != null ? dg.getId() : null)
                .dispatchGroupCode(dg != null ? dg.getGroupCode() : null)
                .dispatchGroupName(dg != null ? dg.getName() : null)
                .activeUpstreamsCount(activeUpstreams)
                .modelExists(model != null)
                .modelActive(model != null && Boolean.TRUE.equals(model.getIsActive()))
                .modelMaintenance(model != null && Boolean.TRUE.equals(model.getIsMaintenance()))
                .costCredits(config.getCostCredits())
                .temperature(config.getTemperature())
                .maxTokens(config.getMaxTokens())
                .timeoutMs(config.getTimeoutMs())
                .baseSystemPrompt(
                        config.getBaseSystemPrompt() != null && !config.getBaseSystemPrompt().isBlank()
                                ? config.getBaseSystemPrompt()
                                : ScriptStyleCatalog.DEFAULT_BASE_SYSTEM_PROMPT
                )
                .stylePrompts(ScriptStyleCatalog.parseStylesOrDefault(config.getStylePromptsJson()))
                .isActive(config.getIsActive())
                .createdAt(config.getCreatedAt())
                .updatedAt(config.getUpdatedAt())
                .build();
    }

    private ScriptHistoryResponse mapToHistoryResponse(
            ScriptHistory history,
            boolean includeSystemPrompt,
            BigDecimal availableBalance
    ) {
        return ScriptHistoryResponse.builder()
                .id(history.getId())
                .requestUuid(history.getRequestUuid())
                .userEmail(history.getUserEmail())
                .story(history.getStory())
                .narrationStyle(history.getNarrationStyle())
                .narrationStyleLabel(history.getNarrationStyleLabel())
                .customStylePrompt(history.getCustomStylePrompt())
                .language(history.getLanguage())
                .modelId(history.getModelId())
                .provider(history.getProvider())
                .resolvedSystemPrompt(includeSystemPrompt ? history.getResolvedSystemPrompt() : null)
                .title(history.getGeneratedTitle())
                .script(history.getGeneratedScript())
                .wordCount(history.getWordCount())
                .sources(parseSources(history.getSourcesJson()))
                .costCredits(history.getCostCredits())
                .refunded(history.getRefunded())
                .status(history.getStatus())
                .errorMessage(includeSystemPrompt
                        ? history.getErrorMessage()
                        : PublicErrorMessages.SCRIPT_GENERATION_FAILED)
                .durationMs(history.getDurationMs())
                .availableBalance(availableBalance)
                .createdAt(history.getCreatedAt())
                .finishedAt(history.getFinishedAt())
                .build();
    }

    private int countWords(String text) {
        if (text == null || text.isBlank()) return 0;
        return text.trim().split("\\s+").length;
    }

    private String serializeSources(List<ScriptSourceDto> sources) {
        if (sources == null || sources.isEmpty()) return "[]";
        try {
            return MAPPER.writeValueAsString(sources);
        } catch (Exception e) {
            return "[]";
        }
    }

    private List<ScriptSourceDto> parseSources(String sourcesJson) {
        if (sourcesJson == null || sourcesJson.isBlank()) return Collections.emptyList();
        try {
            return MAPPER.readValue(sourcesJson, new TypeReference<List<ScriptSourceDto>>() {});
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }
}
