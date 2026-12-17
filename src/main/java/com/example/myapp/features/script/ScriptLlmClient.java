package com.example.myapp.features.script;

import com.example.myapp.features.gateway.*;
import com.example.myapp.features.requestaudit.RequestAuditService;
import com.example.myapp.features.script.dto.ScriptSourceDto;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Executes script-rewriting requests through the configured {@link AiModel} in the AI Gateway
 * (`AiModel -> AiCapability -> AiDispatchGroup -> AiUpstreamEndpoint`) with automatic failover.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ScriptLlmClient {

    private final RestTemplate restTemplate;
    private final AiModelRepository aiModelRepository;
    private final AiCapabilityRepository aiCapabilityRepository;
    private final AiUpstreamEndpointRepository aiUpstreamEndpointRepository;
    private final UpstreamHttpUtil upstreamHttpUtil;

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final ObjectMapper LENIENT_MAPPER = JsonMapper.builder()
            .enable(JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS)
            .build();

    private static final List<String> PREFERRED_SCRIPT_CAPS = List.of("script", "chat", "text", "llm");

    public LlmGenerationResult generate(
            ScriptConfig config,
            String systemPrompt,
            String userStory,
            String language
    ) {
        String userMessage = buildUserMessage(userStory, language);
        RawCompletionResult raw = generateRawCompletion(config, systemPrompt, userMessage, userStory, language);
        LlmGenerationResult parsed = parseStructuredContent(raw.text(), raw.sources(), raw.rawEnvelope());
        return new LlmGenerationResult(
                parsed.title(),
                parsed.script(),
                parsed.sources(),
                raw.rawEnvelope(),
                raw.upstreamName(),
                raw.endpointUrl(),
                raw.httpMethod(),
                raw.renderedRequestBody(),
                raw.apiKeyMasked()
        );
    }

    public RawCompletionResult generateRawCompletion(
            ScriptConfig config,
            String systemPrompt,
            String userMessage,
            String rawStory,
            String language
    ) {
        return generateRawCompletion(config, systemPrompt, userMessage, rawStory, language, true);
    }

    public RawCompletionResult generateRawCompletion(
            ScriptConfig config,
            String systemPrompt,
            String userMessage,
            String rawStory,
            String language,
            boolean expectJson
    ) {
        String modelId = config.getModelId() != null ? config.getModelId().trim() : "";
        if (modelId.isBlank()) {
            throw new IllegalStateException("Chưa chọn AI Model trong cấu hình Admin.");
        }

        AiModel model = aiModelRepository.findById(modelId)
                .orElseThrow(() -> new IllegalStateException(
                        "AI Model '" + modelId + "' chưa tồn tại trong danh mục AI Models."));

        if (!Boolean.TRUE.equals(model.getIsActive())) {
            throw new IllegalStateException("AI Model '" + model.getName() + "' hiện đang tắt trong AI Models.");
        }
        if (Boolean.TRUE.equals(model.getIsMaintenance())) {
            throw new IllegalStateException("AI Model '" + model.getName() + "' hiện đang ở chế độ bảo trì.");
        }

        AiCapability capability = resolveCapabilityForScript(model);
        if (capability == null || capability.getDispatchGroup() == null) {
            throw new IllegalStateException(
                    "AI Model '" + model.getName() + "' (" + modelId + ") chưa được gắn Cụm Điều Phối (Dispatch Group) trong Admin > AI Gateway.");
        }

        AiDispatchGroup dispatchGroup = capability.getDispatchGroup();
        List<AiUpstreamEndpoint> upstreams = aiUpstreamEndpointRepository
                .findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(dispatchGroup.getId());

        if (upstreams.isEmpty()) {
            throw new IllegalStateException(
                    "Cụm Điều Phối '" + dispatchGroup.getName() + "' của model '" + model.getName() + "' chưa có Upstream Node active nào trong Admin > AI Gateway.");
        }

        int attempts = 0;
        List<String> errors = new ArrayList<>();
        long timeoutBudgetMs = Math.max(15_000L, config.getTimeoutMs() != null ? config.getTimeoutMs() : 120_000L);
        long deadlineMs = System.currentTimeMillis() + timeoutBudgetMs;

        for (AiUpstreamEndpoint upstream : upstreams) {
            if ("SUSPENDED".equalsIgnoreCase(upstream.getHealthStatus())
                    && upstream.getConsecutiveFailures() != null
                    && upstream.getConsecutiveFailures() > 5) {
                log.warn("Script upstream '{}' is SUSPENDED by Circuit Breaker, skipping", upstream.getName());
                continue;
            }
            if (attempts > 0 && System.currentTimeMillis() >= deadlineMs) {
                errors.add("Hết thời gian chờ (" + timeoutBudgetMs + "ms) trước khi thử node tiếp theo");
                break;
            }

            attempts++;
            try {
                log.info("Executing script completion via model '{}' upstream #{} [Priority {}]: {}",
                        model.getId(), attempts, upstream.getPriority(), upstream.getName());

                RawCompletionResult result = callUpstreamRaw(
                        upstream, model, config, systemPrompt, userMessage, rawStory, language, expectJson);

                upstream.setConsecutiveFailures(0);
                upstream.setHealthStatus("HEALTHY");
                aiUpstreamEndpointRepository.save(upstream);

                return result;
            } catch (Exception ex) {
                log.error("Script upstream '{}' failed: {}", upstream.getName(), ex.getMessage());
                errors.add(upstream.getName() + " -> " + ex.getMessage());

                int nextFailures = (upstream.getConsecutiveFailures() != null ? upstream.getConsecutiveFailures() : 0) + 1;
                upstream.setConsecutiveFailures(nextFailures);
                upstream.setLastFailedAt(LocalDateTime.now());
                upstream.setLastErrorMessage(ex.getMessage());
                if (nextFailures >= 3) {
                    upstream.setHealthStatus("DEGRADED");
                }
                aiUpstreamEndpointRepository.save(upstream);
            }
        }

        throw new IllegalStateException(
                "Tất cả " + attempts + " upstream node cho model '" + model.getName() + "' đều thất bại: "
                        + String.join("; ", errors));
    }

    public AiCapability resolveCapabilityForScript(AiModel model) {
        List<AiCapability> activeCaps = aiCapabilityRepository.findByModelIdAndIsActiveTrue(model.getId());
        if (activeCaps == null || activeCaps.isEmpty()) {
            return null;
        }
        for (String preferred : PREFERRED_SCRIPT_CAPS) {
            for (AiCapability cap : activeCaps) {
                if (preferred.equalsIgnoreCase(cap.getCapabilityCode()) && cap.getDispatchGroup() != null) {
                    return cap;
                }
            }
        }
        return activeCaps.stream()
                .filter(c -> c.getDispatchGroup() != null)
                .findFirst()
                .orElse(null);
    }

    RawCompletionResult callUpstreamRaw(
            AiUpstreamEndpoint upstream,
            AiModel model,
            ScriptConfig config,
            String systemPrompt,
            String userMessage,
            String rawStory,
            String language
    ) {
        return callUpstreamRaw(upstream, model, config, systemPrompt, userMessage, rawStory, language, true);
    }

    RawCompletionResult callUpstreamRaw(
            AiUpstreamEndpoint upstream,
            AiModel model,
            ScriptConfig config,
            String systemPrompt,
            String userMessage,
            String rawStory,
            String language,
            boolean expectJson
    ) {
        String apiKey = upstream.getApiKeyEncrypted() != null ? upstream.getApiKeyEncrypted().trim() : "";
        String url = resolveUrl(upstream.getEndpointUrl(), model.getId(), apiKey);
        if (url == null || url.isBlank()) {
            throw new IllegalStateException("Upstream endpoint thiếu Endpoint URL");
        }

        HttpHeaders headers = buildHeaders(upstream, model.getId(), apiKey);
        HttpMethod method = HttpMethod.valueOf(
                upstream.getHttpMethod() != null ? upstream.getHttpMethod().toUpperCase() : "POST");

        String body = buildRequestBody(
                upstream, url, model.getId(), config, systemPrompt, userMessage, rawStory, language, expectJson);
        String sentBody = method == HttpMethod.GET ? null : body;

        String rawResponse;
        try {
            HttpEntity<String> entity = new HttpEntity<>(sentBody, headers);
            ResponseEntity<String> resp = restTemplate.exchange(url, method, entity, String.class);
            if (!resp.getStatusCode().is2xxSuccessful() || resp.getBody() == null) {
                throw new IllegalStateException("Upstream phản hồi HTTP " + resp.getStatusCode().value());
            }
            rawResponse = resp.getBody();
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 400
                    && body != null
                    && body.contains("\"response_format\"")
                    && ex.getResponseBodyAsString().contains("response_format")) {
                String retryBody = stripResponseFormatField(body);
                sentBody = retryBody;
                HttpEntity<String> retryEntity = new HttpEntity<>(retryBody, headers);
                ResponseEntity<String> resp = restTemplate.exchange(url, method, retryEntity, String.class);
                rawResponse = resp.getBody();
            } else {
                throw new IllegalStateException(extractUpstreamError(ex), ex);
            }
        }

        String sanitizedUrl = RequestAuditService.sanitizeWithApiKey(url, apiKey);
        String sanitizedBody = RequestAuditService.sanitizeWithApiKey(sentBody, apiKey);
        String maskedKey = RequestAuditService.maskApiKey(apiKey);
        return interpretRawResponse(upstream, rawResponse, sanitizedUrl, method.name(), sanitizedBody, maskedKey);
    }

    LlmGenerationResult callUpstreamEndpoint(
            AiUpstreamEndpoint upstream,
            AiModel model,
            ScriptConfig config,
            String systemPrompt,
            String userMessage,
            String rawStory,
            String language
    ) {
        RawCompletionResult raw = callUpstreamRaw(upstream, model, config, systemPrompt, userMessage, rawStory, language);
        LlmGenerationResult parsed = parseStructuredContent(raw.text(), raw.sources(), raw.rawEnvelope());
        return new LlmGenerationResult(
                parsed.title(),
                parsed.script(),
                parsed.sources(),
                raw.rawEnvelope(),
                raw.upstreamName(),
                raw.endpointUrl(),
                raw.httpMethod(),
                raw.renderedRequestBody(),
                raw.apiKeyMasked()
        );
    }

    private RawCompletionResult interpretRawResponse(
            AiUpstreamEndpoint upstream,
            String rawResponse,
            String endpointUrl,
            String httpMethod,
            String renderedRequestBody,
            String apiKeyMasked
    ) {
        if (rawResponse == null || rawResponse.isBlank()) {
            throw new IllegalStateException("Upstream trả về nội dung trống.");
        }

        JsonNode root;
        try {
            root = MAPPER.readTree(rawResponse);
        } catch (Exception ex) {
            return new RawCompletionResult(rawResponse, Collections.emptyList(), rawResponse, upstream.getName(), endpointUrl, httpMethod, renderedRequestBody, apiKeyMasked);
        }

        String mappedTitle = firstNonBlank(
                upstreamHttpUtil.resolveMapping(upstream, root, "title"),
                upstreamHttpUtil.resolveMapping(upstream, root, "script_title")
        );
        String mappedScript = firstNonBlank(
                upstreamHttpUtil.resolveMapping(upstream, root, "output_text"),
                upstreamHttpUtil.resolveMapping(upstream, root, "script"),
                upstreamHttpUtil.resolveMapping(upstream, root, "content"),
                upstreamHttpUtil.resolveMapping(upstream, root, "text"),
                upstreamHttpUtil.resolveMapping(upstream, root, "output_url")
        );

        List<ScriptSourceDto> sources = extractGeminiGroundingSources(root);

        if (mappedScript != null && !mappedScript.isBlank()) {
            String combined = (mappedTitle != null && !mappedTitle.isBlank())
                    ? (mappedTitle + "\n\n" + mappedScript)
                    : mappedScript;
            return new RawCompletionResult(combined, sources, rawResponse, upstream.getName(), endpointUrl, httpMethod, renderedRequestBody, apiKeyMasked);
        }

        String openAiText = extractOpenAiText(root);
        if (openAiText != null && !openAiText.isBlank()) {
            return new RawCompletionResult(openAiText, sources, rawResponse, upstream.getName(), endpointUrl, httpMethod, renderedRequestBody, apiKeyMasked);
        }

        String geminiText = extractGeminiText(root);
        if (geminiText != null && !geminiText.isBlank()) {
            return new RawCompletionResult(geminiText, sources, rawResponse, upstream.getName(), endpointUrl, httpMethod, renderedRequestBody, apiKeyMasked);
        }

        String anthropicText = extractAnthropicText(root);
        if (anthropicText != null && !anthropicText.isBlank()) {
            return new RawCompletionResult(anthropicText, sources, rawResponse, upstream.getName(), endpointUrl, httpMethod, renderedRequestBody, apiKeyMasked);
        }

        throw new IllegalStateException("Không tìm thấy nội dung văn bản trong response của upstream '" + upstream.getName() + "'.");
    }

    private String buildRequestBody(
            AiUpstreamEndpoint upstream,
            String resolvedUrl,
            String modelId,
            ScriptConfig config,
            String systemPrompt,
            String userMessage,
            String rawStory,
            String language,
            boolean expectJson
    ) {
        String tpl = upstream.getRequestBodyTemplate() != null ? upstream.getRequestBodyTemplate().trim() : "";
        boolean hasLlmPlaceholders = tpl.contains("{{SYSTEM_PROMPT}}")
                || tpl.contains("\"messages\"")
                || tpl.contains("\"systemInstruction\"")
                || tpl.contains("\"system_instruction\"")
                || (!tpl.isBlank() && !"{}".equals(tpl) && tpl.contains("{{PROMPT}}"));

        if (hasLlmPlaceholders) {
            double temp = config.getTemperature() != null ? config.getTemperature() : 0.75;
            int maxTokens = config.getMaxTokens() != null && config.getMaxTokens() > 0 ? config.getMaxTokens() : 4096;

            String combinedPrompt = tpl.contains("{{SYSTEM_PROMPT}}")
                    ? userMessage
                    : systemPrompt + "\n\n" + userMessage;

            String out = tpl;
            out = out.replace("{{MODEL}}", escapeJsonStringContent(modelId))
                    .replace("{{model}}", escapeJsonStringContent(modelId))
                    .replace("{{SYSTEM_PROMPT}}", escapeJsonStringContent(systemPrompt))
                    .replace("{{PROMPT}}", escapeJsonStringContent(combinedPrompt))
                    .replace("{{prompt}}", escapeJsonStringContent(combinedPrompt))
                    .replace("{{STORY}}", escapeJsonStringContent(rawStory != null ? rawStory : ""))
                    .replace("{{LANGUAGE}}", escapeJsonStringContent(language != null ? language : "vi"))
                    .replace("{{API_KEY}}", escapeJsonStringContent(
                            upstream.getApiKeyEncrypted() != null ? upstream.getApiKeyEncrypted() : ""))
                    .replace("{{TEMPERATURE}}", String.valueOf(temp))
                    .replace("{{MAX_TOKENS}}", String.valueOf(maxTokens));
            if (!expectJson) {
                out = stripJsonEnforcementFields(out);
            }
            return out;
        }

        // Default structured LLM payload when upstream template wasn't specialized for chat prompts
        try {
            double temp = config.getTemperature() != null ? config.getTemperature() : 0.75;
            int maxTokens = config.getMaxTokens() != null && config.getMaxTokens() > 0 ? config.getMaxTokens() : 4096;

            if (resolvedUrl.contains(":generateContent") || resolvedUrl.contains("generativelanguage.googleapis.com/v1beta/models")) {
                Map<String, Object> generationConfig = new LinkedHashMap<>();
                generationConfig.put("temperature", temp);
                generationConfig.put("maxOutputTokens", maxTokens);
                if (expectJson) {
                    generationConfig.put("responseMimeType", "application/json");
                }

                Map<String, Object> body = new LinkedHashMap<>();
                body.put("systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))));
                body.put("contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", userMessage)))));
                body.put("generationConfig", generationConfig);
                return MAPPER.writeValueAsString(body);
            }

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", modelId);
            body.put("messages", List.of(
                    Map.of("role", "system", "content", systemPrompt),
                    Map.of("role", "user", "content", userMessage)
            ));
            body.put("temperature", temp);
            body.put("max_tokens", maxTokens);
            if (expectJson) {
                body.put("response_format", Map.of("type", "json_object"));
            }
            return MAPPER.writeValueAsString(body);
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể tạo JSON request cho LLM upstream: " + ex.getMessage(), ex);
        }
    }

    private String stripJsonEnforcementFields(String bodyJson) {
        try {
            JsonNode node = MAPPER.readTree(bodyJson);
            if (node instanceof com.fasterxml.jackson.databind.node.ObjectNode obj) {
                obj.remove("response_format");
                JsonNode genCfg = obj.get("generationConfig");
                if (genCfg instanceof com.fasterxml.jackson.databind.node.ObjectNode genObj) {
                    genObj.remove("responseMimeType");
                }
                return MAPPER.writeValueAsString(obj);
            }
        } catch (Exception ignored) {
        }
        return bodyJson;
    }

    private String stripResponseFormatField(String bodyJson) {
        try {
            JsonNode node = MAPPER.readTree(bodyJson);
            if (node instanceof com.fasterxml.jackson.databind.node.ObjectNode obj) {
                obj.remove("response_format");
                return MAPPER.writeValueAsString(obj);
            }
        } catch (Exception ignored) {
        }
        return bodyJson;
    }

    private HttpHeaders buildHeaders(AiUpstreamEndpoint endpoint, String modelId, String apiKey) {
        HttpHeaders headers = new HttpHeaders();
        Map<String, String> template = parseStringMap(endpoint.getHeadersTemplate());
        for (Map.Entry<String, String> entry : template.entrySet()) {
            String value = entry.getValue()
                    .replace("{{API_KEY}}", apiKey != null ? apiKey : "")
                    .replace("{{MODEL}}", modelId != null ? modelId : "");
            headers.add(entry.getKey(), value);
        }
        if (!headers.containsKey("Content-Type") && !headers.containsKey("content-type")) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        return headers;
    }

    private String resolveUrl(String endpointUrl, String modelId, String apiKey) {
        if (endpointUrl == null) return null;
        return endpointUrl.trim()
                .replace("{{MODEL}}", modelId != null ? modelId : "")
                .replace("{model}", modelId != null ? modelId : "")
                .replace("{{API_KEY}}", apiKey != null ? apiKey : "");
    }

    private String escapeJsonStringContent(String value) {
        if (value == null) return "";
        try {
            String quoted = MAPPER.writeValueAsString(value);
            return quoted.substring(1, quoted.length() - 1);
        } catch (Exception e) {
            return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
        }
    }

    private String extractOpenAiText(JsonNode root) {
        JsonNode contentNode = root.path("choices").path(0).path("message").path("content");
        if (contentNode.isArray()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode part : contentNode) {
                if (part.hasNonNull("text")) {
                    sb.append(part.get("text").asText());
                }
            }
            if (!sb.isEmpty()) return sb.toString();
        } else if (contentNode.isTextual() && !contentNode.asText().isBlank()) {
            return contentNode.asText();
        }
        if (root.hasNonNull("output_text")) {
            return root.get("output_text").asText("");
        }
        return null;
    }

    private String extractGeminiText(JsonNode root) {
        JsonNode parts = root.path("candidates").path(0).path("content").path("parts");
        if (parts.isArray()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode part : parts) {
                if (part.hasNonNull("text")) {
                    sb.append(part.get("text").asText());
                }
            }
            if (!sb.isEmpty()) return sb.toString();
        }
        return null;
    }

    private List<ScriptSourceDto> extractGeminiGroundingSources(JsonNode root) {
        List<ScriptSourceDto> sources = new ArrayList<>();
        JsonNode groundingChunks = root.path("candidates").path(0).path("groundingMetadata").path("groundingChunks");
        if (groundingChunks.isArray()) {
            for (JsonNode chunk : groundingChunks) {
                JsonNode web = chunk.path("web");
                if (!web.isMissingNode() && web.hasNonNull("uri")) {
                    sources.add(ScriptSourceDto.builder()
                            .title(web.path("title").asText(web.get("uri").asText()))
                            .url(web.get("uri").asText())
                            .build());
                }
            }
        }
        return sources;
    }

    private String extractAnthropicText(JsonNode root) {
        JsonNode content = root.path("content");
        if (content.isArray()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode item : content) {
                if ("text".equalsIgnoreCase(item.path("type").asText()) || item.hasNonNull("text")) {
                    sb.append(item.path("text").asText(""));
                }
            }
            if (!sb.isEmpty()) return sb.toString();
        }
        return null;
    }

    LlmGenerationResult parseStructuredContent(
            String rawContent,
            List<ScriptSourceDto> externalSources,
            String rawEnvelope
    ) {
        String cleaned = stripCodeFences(rawContent).trim();
        String jsonCandidate = extractJsonObject(cleaned);

        if (jsonCandidate != null) {
            try {
                JsonNode parsed = LENIENT_MAPPER.readTree(jsonCandidate);
                String title = parsed.path("title").asText("").trim();
                String script = parsed.path("script").asText("").trim();
                if (!script.isBlank()) {
                    List<ScriptSourceDto> mergedSources = new ArrayList<>(externalSources);
                    JsonNode jsonSources = parsed.path("sources");
                    if (mergedSources.isEmpty() && jsonSources.isArray()) {
                        for (JsonNode s : jsonSources) {
                            String url = s.path("url").asText("").trim();
                            String srcTitle = s.path("title").asText(url).trim();
                            if (!url.isBlank()) {
                                mergedSources.add(ScriptSourceDto.builder().title(srcTitle).url(url).build());
                            }
                        }
                    }
                    return new LlmGenerationResult(
                            normalizeTitle(title, script),
                            normalizeScriptBody(script),
                            mergedSources,
                            rawEnvelope,
                            null,
                            null
                    );
                }
            } catch (Exception ignored) {
                // Fall back to plain prose handling below
            }
        }

        String[] paragraphs = cleaned.split("\\R\\s*\\R", 2);
        String fallbackTitle = "";
        String fallbackScript = cleaned;
        if (paragraphs.length == 2 && paragraphs[0].trim().length() <= 160 && !paragraphs[0].contains(". ")) {
            fallbackTitle = paragraphs[0].replaceFirst("^(?i)(title|tiêu đề)\\s*:\\s*", "").trim();
            fallbackScript = paragraphs[1].trim();
        }
        return new LlmGenerationResult(
                normalizeTitle(fallbackTitle, fallbackScript),
                normalizeScriptBody(fallbackScript),
                externalSources,
                rawEnvelope,
                null,
                null
        );
    }

    private String buildUserMessage(String story, String language) {
        String cleanStory = story != null ? story.trim() : "";
        if ("en".equalsIgnoreCase(language)) {
            return "Rewrite and expand the following story/premise into a complete voiceover narration script strictly following the system style & JSON format rules:\n\n"
                    + cleanStory;
        }
        return "Hãy viết lại và phát triển ý tưởng / câu chuyện dưới đây thành một kịch bản lời kể (voiceover narration) hoàn chỉnh theo đúng phong cách đã chọn và trả về đúng định dạng JSON:\n\n"
                + cleanStory;
    }

    private String extractUpstreamError(RestClientResponseException ex) {
        String body = ex.getResponseBodyAsString();
        try {
            JsonNode root = MAPPER.readTree(body);
            String msg = root.path("error").path("message").asText("");
            if (!msg.isBlank()) {
                return "AI Model trả lỗi HTTP " + ex.getStatusCode().value() + ": " + msg;
            }
        } catch (Exception ignored) {
        }
        String snippet = body != null && body.length() > 300 ? body.substring(0, 300) : body;
        return "AI Model trả lỗi HTTP " + ex.getStatusCode().value() + (snippet != null && !snippet.isBlank() ? ": " + snippet : "");
    }

    private Map<String, String> parseStringMap(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<LinkedHashMap<String, String>>() {});
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) return c;
        }
        return null;
    }

    private String stripCodeFences(String text) {
        if (text == null) return "";
        String t = text.trim();
        if (t.startsWith("```")) {
            int firstNewline = t.indexOf('\n');
            if (firstNewline > 0) {
                t = t.substring(firstNewline + 1);
            }
            if (t.endsWith("```")) {
                t = t.substring(0, t.length() - 3);
            }
        }
        return t.trim();
    }

    private String extractJsonObject(String text) {
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1);
        }
        return null;
    }

    private String normalizeTitle(String title, String script) {
        String clean = title != null ? title.replaceAll("\\s+", " ").trim() : "";
        if (!clean.isBlank()) {
            return clean.length() > 160 ? clean.substring(0, 157) + "..." : clean;
        }
        String firstSentence = script != null ? script.split("[.!?\n]", 2)[0].trim() : "Kịch bản AI";
        if (firstSentence.isBlank()) {
            return "Kịch bản AI";
        }
        return firstSentence.length() > 120 ? firstSentence.substring(0, 117) + "..." : firstSentence;
    }

    private String normalizeScriptBody(String script) {
        if (script == null) return "";
        return script.replace("\r\n", "\n").replaceAll("\n{3,}", "\n\n").trim();
    }

    public String extractCleanJsonObject(String text) {
        return extractJsonObject(stripCodeFences(text).trim());
    }

    public JsonNode readLenientJson(String jsonText) {
        try {
            return LENIENT_MAPPER.readTree(jsonText);
        } catch (Exception e) {
            return null;
        }
    }

    public record RawCompletionResult(
            String text,
            List<ScriptSourceDto> sources,
            String rawEnvelope,
            String upstreamName,
            String endpointUrl,
            String httpMethod,
            String renderedRequestBody,
            String apiKeyMasked
    ) {
        public RawCompletionResult(
                String text,
                List<ScriptSourceDto> sources,
                String rawEnvelope,
                String upstreamName,
                String endpointUrl
        ) {
            this(text, sources, rawEnvelope, upstreamName, endpointUrl, null, null, null);
        }
    }

    public record LlmGenerationResult(
            String title,
            String script,
            List<ScriptSourceDto> sources,
            String rawEnvelope,
            String upstreamName,
            String endpointUrl,
            String httpMethod,
            String renderedRequestBody,
            String apiKeyMasked
    ) {
        public LlmGenerationResult(
                String title,
                String script,
                List<ScriptSourceDto> sources,
                String rawEnvelope,
                String upstreamName,
                String endpointUrl
        ) {
            this(title, script, sources, rawEnvelope, upstreamName, endpointUrl, null, null, null);
        }
    }
}
