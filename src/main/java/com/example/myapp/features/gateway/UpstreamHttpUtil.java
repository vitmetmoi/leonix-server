package com.example.myapp.features.gateway;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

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

    /**
     * Execute the dispatch call against the endpoint using its configured method/URL/body/headers
     * and return the parsed JSON root of the response. Throws on transport or HTTP error so the
     * caller can fail over to the next upstream.
     */
    public JsonNode executeCall(AiUpstreamEndpoint endpoint, Map<String, Object> params) {
        String url = resolveTemplate(endpoint.getEndpointUrl(), params);
        HttpHeaders headers = buildHeaders(endpoint, params);
        String body = "GET".equalsIgnoreCase(endpoint.getHttpMethod()) ? null : resolveTemplate(endpoint.getRequestBodyTemplate(), params);

        HttpEntity<String> entity = new HttpEntity<>(body, headers);
        HttpMethod method = HttpMethod.valueOf(endpoint.getHttpMethod() != null ? endpoint.getHttpMethod().toUpperCase() : "POST");

        ResponseEntity<String> resp = restTemplate.exchange(url, method, entity, String.class);
        log.debug("Upstream {} responded with body length {}", endpoint.getName(), resp.getBody() != null ? resp.getBody().length() : 0);
        return parse(resp.getBody());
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
