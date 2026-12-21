package com.example.myapp.features.gateway;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Shared helpers for calling configured upstream AI endpoints (dispatch + poll) and for
 * interpreting their responses through the per-endpoint {@code responseMapping} template.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class UpstreamHttpUtil {

    private final RestTemplate restTemplate;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public String renderRequestBody(AiUpstreamEndpoint endpoint, Map<String, Object> params) {
        if (endpoint == null || "GET".equalsIgnoreCase(endpoint.getHttpMethod())) {
            return null;
        }
        return resolveBodyTemplate(endpoint.getRequestBodyTemplate(), params);
    }

    /**
     * Execute the dispatch call against the endpoint using its configured method/URL/body/headers
     * and return the parsed JSON root of the response. Retries once on transient transport EOF/reset
     * before any HTTP response is received, and throws otherwise so caller can fail over cleanly.
     */
    public JsonNode executeCall(AiUpstreamEndpoint endpoint, Map<String, Object> params) {
        return executeCallWithRenderedBody(endpoint, params, renderRequestBody(endpoint, params));
    }

    public JsonNode executeCallWithRenderedBody(
            AiUpstreamEndpoint endpoint,
            Map<String, Object> params,
            String renderedBody
    ) {
        String url = resolveTemplate(endpoint.getEndpointUrl(), params);
        HttpHeaders headers = buildHeaders(endpoint, params);

        HttpEntity<String> entity = new HttpEntity<>(renderedBody, headers);
        HttpMethod method = HttpMethod.valueOf(endpoint.getHttpMethod() != null ? endpoint.getHttpMethod().toUpperCase() : "POST");

        ResponseEntity<String> resp = exchangeWithTransientRetry(endpoint.getName(), url, method, entity);
        log.debug("Upstream {} responded with body length {}", endpoint.getName(), resp.getBody() != null ? resp.getBody().length() : 0);
        return parse(resp.getBody());
    }

    /**
     * Upload a local reference file to an upstream multipart media endpoint (e.g. Jenca
     * {@code /v1/media/upload}) using the same endpoint authentication headers.
     */
    public JsonNode executeMultipartUpload(
            AiUpstreamEndpoint endpoint,
            String uploadUrl,
            Map<String, Object> params,
            Path filePath
    ) {
        return executeMultipartWithRetry(
                endpoint,
                uploadUrl,
                params,
                new FileSystemResource(filePath),
                filePath.getFileName().toString()
        );
    }

    /**
     * Upload in-memory image bytes to an upstream multipart media endpoint using the endpoint's
     * authentication headers and respecting HTTP 429 {@code Retry-After} once.
     */
    public JsonNode executeMultipartBytesUpload(
            AiUpstreamEndpoint endpoint,
            String uploadUrl,
            Map<String, Object> params,
            byte[] bytes,
            String filename
    ) {
        String safeName = (filename != null && !filename.isBlank()) ? filename : "reference.png";
        ByteArrayResource resource = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return safeName;
            }
        };
        return executeMultipartWithRetry(endpoint, uploadUrl, params, resource, safeName);
    }

    public byte[] downloadRemoteBytes(String fileUrl) {
        ResponseEntity<byte[]> resp = restTemplate.exchange(fileUrl, HttpMethod.GET, HttpEntity.EMPTY, byte[].class);
        return resp.getBody();
    }

    private JsonNode executeMultipartWithRetry(
            AiUpstreamEndpoint endpoint,
            String uploadUrl,
            Map<String, Object> params,
            org.springframework.core.io.Resource fileResource,
            String filename
    ) {
        HttpHeaders headers = buildHeaders(endpoint, params);
        headers.remove(HttpHeaders.CONTENT_TYPE);
        headers.remove("content-type");
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        if (!headers.containsKey(HttpHeaders.AUTHORIZATION)
                && endpoint.getApiKeyEncrypted() != null
                && !endpoint.getApiKeyEncrypted().isBlank()) {
            headers.setBearerAuth(endpoint.getApiKeyEncrypted());
        }

        HttpHeaders partHeaders = new HttpHeaders();
        partHeaders.setContentDisposition(ContentDisposition.formData().name("file").filename(filename).build());
        MediaType partMediaType = guessImageMediaType(filename);
        if (partMediaType != null) {
            partHeaders.setContentType(partMediaType);
        }

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new HttpEntity<>(fileResource, partHeaders));

        HttpEntity<MultiValueMap<String, Object>> entity = new HttpEntity<>(body, headers);
        String callLabel = endpoint.getName() + " [media-upload]";

        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                ResponseEntity<String> resp = exchangeWithTransientRetry(callLabel, uploadUrl, HttpMethod.POST, entity);
                return parse(resp.getBody());
            } catch (HttpClientErrorException ex) {
                if (attempt == 1 && ex.getStatusCode() == HttpStatus.TOO_MANY_REQUESTS) {
                    long delaySeconds = parseRetryAfterSeconds(ex.getResponseHeaders());
                    log.warn("Upstream '{}' returned 429 on media upload, waiting {}s before retry",
                            endpoint.getName(), delaySeconds);
                    try {
                        Thread.sleep(delaySeconds * 1000L);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw ex;
                    }
                    continue;
                }
                throw ex;
            }
        }
        throw new IllegalStateException("Unexpected retry termination for media upload " + uploadUrl);
    }

    private long parseRetryAfterSeconds(HttpHeaders headers) {
        if (headers != null) {
            String raw = headers.getFirst(HttpHeaders.RETRY_AFTER);
            if (raw != null && !raw.isBlank()) {
                try {
                    long parsed = Long.parseLong(raw.trim());
                    return Math.max(1L, Math.min(10L, parsed));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return 2L;
    }

    private MediaType guessImageMediaType(String filename) {
        if (filename == null) return MediaType.IMAGE_PNG;
        String lower = filename.toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return MediaType.IMAGE_JPEG;
        if (lower.endsWith(".webp")) return MediaType.valueOf("image/webp");
        if (lower.endsWith(".gif")) return MediaType.IMAGE_GIF;
        if (lower.endsWith(".png")) return MediaType.IMAGE_PNG;
        return MediaType.APPLICATION_OCTET_STREAM;
    }

    private ResponseEntity<String> exchangeWithTransientRetry(
            String endpointName,
            String url,
            HttpMethod method,
            HttpEntity<?> entity
    ) {
        int maxAttempts = 2;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return restTemplate.exchange(url, method, entity, String.class);
            } catch (ResourceAccessException ex) {
                if (attempt < maxAttempts && isTransientIoError(ex)) {
                    log.warn("Transient I/O error calling '{}' ({}), retrying attempt #{}: {}",
                            endpointName, url, attempt + 1, ex.getMessage());
                    try {
                        Thread.sleep(400L);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw ex;
                    }
                    continue;
                }
                throw ex;
            }
        }
        throw new IllegalStateException("Unexpected retry termination for " + url);
    }

    private boolean isTransientIoError(Throwable ex) {
        Throwable cur = ex;
        while (cur != null) {
            String msg = cur.getMessage() != null ? cur.getMessage().toLowerCase() : "";
            if (msg.contains("unexpected end of file")
                    || msg.contains("eof")
                    || msg.contains("connection reset")
                    || msg.contains("broken pipe")
                    || msg.contains("goaway")) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    /**
     * Execute a status-poll GET against the endpoint's {@code pollingUrlTemplate}, substituting the
     * worker task id, and return the parsed JSON root.
     */
    public JsonNode executePoll(AiUpstreamEndpoint endpoint, String taskId, Map<String, Object> params) {
        String url = resolvePollingUrl(endpoint, taskId, params);
        if (url == null) {
            throw new IllegalStateException("Endpoint '" + endpoint.getName() + "' has no pollingUrlTemplate");
        }
        HttpHeaders headers = buildHeaders(endpoint, params);
        ResponseEntity<String> resp = restTemplate.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), String.class);
        return parse(resp.getBody());
    }

    private HttpHeaders buildHeaders(AiUpstreamEndpoint endpoint, Map<String, Object> params) {
        HttpHeaders headers = new HttpHeaders();
        Map<String, String> template = parseStringMap(endpoint.getHeadersTemplate());
        String apiKey = endpoint.getApiKeyEncrypted();
        for (Map.Entry<String, String> e : template.entrySet()) {
            String value = e.getValue();
            value = value.replace("{{API_KEY}}", apiKey != null ? apiKey : "");
            if (params != null) {
                for (Map.Entry<String, Object> p : params.entrySet()) {
                    value = value.replace("{{" + p.getKey() + "}}", p.getValue() != null ? p.getValue().toString() : "");
                }
            }
            headers.add(e.getKey(), value);
        }
        if (endpoint.getHttpMethod() == null || !"GET".equalsIgnoreCase(endpoint.getHttpMethod())) {
            if (!headers.containsKey("Content-Type") && !headers.containsKey("content-type")) {
                headers.add("Content-Type", "application/json");
            }
        }
        return headers;
    }

    /**
     * Resolve a known logical field (e.g. "job_id", "status", "output_url", "progress") from the
     * endpoint's responseMapping template against a parsed response root. Returns null when the key
     * or path is not present.
     */
    public String resolveMapping(AiUpstreamEndpoint endpoint, JsonNode root, String key) {
        return resolveFromMapping(endpoint.getResponseMapping(), root, key);
    }

    public String resolvePollMapping(AiUpstreamEndpoint endpoint, JsonNode root, String key) {
        String mappingJson = endpoint.getPollResponseMapping();
        if (mappingJson == null || mappingJson.isBlank() || "{}".equals(mappingJson.trim())) {
            mappingJson = endpoint.getResponseMapping();
        }
        return resolveFromMapping(mappingJson, root, key);
    }

    private String resolveFromMapping(String mappingJson, JsonNode root, String key) {
        Map<String, String> mapping = parseStringMap(mappingJson);
        String path = mapping.get(key);
        if (path == null || root == null) {
            return null;
        }
        JsonNode node = navigate(root, path);
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isArray()) {
            if (node.isEmpty()) return null;
            JsonNode first = node.get(0);
            return first == null || first.isNull() ? null : (first.isTextual() ? first.asText() : first.toString());
        }
        return node.isTextual() ? node.asText() : node.toString();
    }

    public String resolvePollingUrl(AiUpstreamEndpoint endpoint, String taskId, Map<String, Object> params) {
        String tpl = endpoint.getPollingUrlTemplate();
        if (tpl == null || tpl.isBlank()) {
            return null;
        }
        String result = tpl;
        if (taskId != null) {
            result = result.replace("{task_id}", taskId).replace("{{TASK_ID}}", taskId).replace("{{TASKID}}", taskId);
        }
        if (params != null) {
            for (Map.Entry<String, Object> p : params.entrySet()) {
                result = result.replace("{{" + p.getKey() + "}}", p.getValue() != null ? p.getValue().toString() : "");
            }
        }
        return result;
    }

    private String resolveTemplate(String template, Map<String, Object> params) {
        if (template == null || params == null) {
            return template;
        }
        String result = template;
        for (Map.Entry<String, Object> e : params.entrySet()) {
            result = result.replace("{{" + e.getKey() + "}}", e.getValue() != null ? e.getValue().toString() : "");
        }
        return result;
    }

    /**
     * Resolve placeholders inside a JSON request body template, properly escaping strings and
     * serializing collections/maps as JSON arrays/objects (handling both "{{VAR}}" and {{VAR}}).
     */
    private String resolveBodyTemplate(String template, Map<String, Object> params) {
        if (template == null || params == null) {
            return template;
        }
        String result = template;
        for (Map.Entry<String, Object> e : params.entrySet()) {
            String token = "{{" + e.getKey() + "}}";
            if (!result.contains(token)) {
                continue;
            }
            Object val = e.getValue();
            if (val instanceof Collection<?> || val instanceof Map<?, ?>) {
                String jsonVal = serializeJson(val);
                result = result.replace("\"" + token + "\"", jsonVal);
                result = result.replace(token, jsonVal);
            } else if (val instanceof Number || val instanceof Boolean) {
                result = result.replace(token, val.toString());
            } else {
                String escaped = escapeJsonStringContent(val != null ? val.toString() : "");
                result = result.replace(token, escaped);
            }
        }
        return result;
    }

    private String serializeJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private String escapeJsonStringContent(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        try {
            String quoted = MAPPER.writeValueAsString(raw);
            return quoted.length() >= 2 ? quoted.substring(1, quoted.length() - 1) : raw;
        } catch (Exception ex) {
            return raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r");
        }
    }

    private JsonNode navigate(JsonNode root, String path) {
        JsonNode node = root;
        for (String segment : path.split("\\.")) {
            if (node == null || node.isNull()) {
                return null;
            }
            int bracket = segment.indexOf('[');
            if (bracket >= 0) {
                String name = segment.substring(0, bracket);
                String idx = segment.substring(bracket + 1, segment.indexOf(']'));
                if (!name.isEmpty()) {
                    node = node.get(name);
                }
                if (node == null || !node.isArray()) {
                    return null;
                }
                try {
                    node = node.get(Integer.parseInt(idx));
                } catch (NumberFormatException ex) {
                    return null;
                }
            } else {
                node = node.get(segment);
            }
        }
        return node;
    }

    private JsonNode parse(String body) {
        if (body == null || body.isBlank()) {
            return MAPPER.nullNode();
        }
        try {
            return MAPPER.readTree(body);
        } catch (Exception e) {
            log.debug("Upstream returned non-JSON body: {}", e.getMessage());
            return MAPPER.nullNode();
        }
    }

    private Map<String, String> parseStringMap(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<LinkedHashMap<String, String>>() {
            });
        } catch (Exception e) {
            log.warn("Invalid template JSON treated as empty: {}", e.getMessage());
            return new LinkedHashMap<>();
        }
    }
}
