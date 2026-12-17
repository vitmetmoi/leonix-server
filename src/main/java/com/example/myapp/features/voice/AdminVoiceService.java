package com.example.myapp.features.voice;

import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.gateway.AiProvider;
import com.example.myapp.features.gateway.AiProviderRepository;
import com.example.myapp.features.voice.dto.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminVoiceService {

    private final AiProviderRepository aiProviderRepository;
    private final AiVoiceRepository aiVoiceRepository;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public List<AdminVoiceDto> listProviderVoices(String providerId, boolean includeInactive) {
        String cleanProv = VoiceService.normalizeProviderId(providerId);
        List<AiVoice> list = includeInactive
                ? aiVoiceRepository.findByAiProviderIdOrderBySortOrderAscIdAsc(cleanProv)
                : aiVoiceRepository.findByAiProviderIdAndIsActiveTrueOrderBySortOrderAscIdAsc(cleanProv);
        return list.stream().map(AdminVoiceService::toDto).toList();
    }

    @Transactional
    public AdminVoiceDto saveVoice(String providerId, AdminSaveVoiceRequest req) {
        AiProvider prov = requireProvider(providerId);
        String cleanVoiceId = req.getVoiceId().trim();
        AiVoice entity = null;
        if (req.getId() != null) {
            entity = aiVoiceRepository.findById(req.getId()).orElse(null);
            if (entity != null && !entity.getProviderId().equalsIgnoreCase(prov.getId())) {
                throw new IllegalArgumentException("Giọng đọc không thuộc nhà cung cấp " + prov.getId());
            }
        }
        if (entity == null) {
            entity = aiVoiceRepository.findByAiProviderIdAndVoiceId(prov.getId(), cleanVoiceId)
                    .orElseGet(() -> AiVoice.builder().aiProvider(prov).voiceId(cleanVoiceId).source("MANUAL").build());
        }

        entity.setVoiceId(cleanVoiceId);
        entity.setName(truncate(req.getName().trim(), 200));
        entity.setLanguage(truncateNullable(trimOrNull(req.getLanguage()), 50));
        entity.setGender(truncateNullable(trimOrNull(req.getGender()), 50));
        entity.setAge(truncateNullable(trimOrNull(req.getAge()), 50));
        entity.setCategory(truncateNullable(trimOrNull(req.getCategory()), 100));
        entity.setTag(truncateNullable(trimOrNull(req.getTag()), 300));
        entity.setDescription(trimOrNull(req.getDescription()));

        String rawPreview = truncateNullable(trimOrNull(req.getPreviewUrl()), 600);
        String rawImg = truncateNullable(trimOrNull(req.getPreviewImageUrl()), 600);
        if (rawImg == null && VoiceService.isImageUrl(rawPreview)) {
            rawImg = rawPreview;
        }
        entity.setPreviewUrl(rawPreview);
        entity.setPreviewImageUrl(rawImg);

        entity.setDefaultSpeed(req.getDefaultSpeed());
        entity.setDefaultPitch(req.getDefaultPitch());
        if (req.getIsDefault() != null) entity.setIsDefault(req.getIsDefault());
        if (req.getIsActive() != null) entity.setIsActive(req.getIsActive());
        if (req.getSortOrder() != null) entity.setSortOrder(req.getSortOrder());

        return toDto(aiVoiceRepository.save(entity));
    }

    @Transactional
    public void deleteVoice(String providerId, Long id) {
        AiProvider prov = requireProvider(providerId);
        AiVoice voice = aiVoiceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("AiVoice", "id", id));
        if (!voice.getProviderId().equalsIgnoreCase(prov.getId())) {
            throw new IllegalArgumentException("Giọng đọc không thuộc nhà cung cấp " + prov.getId());
        }
        aiVoiceRepository.delete(voice);
    }

    @Transactional
    public AdminBulkVoicesResponse bulkVoices(String providerId, AdminBulkVoicesRequest req) {
        AiProvider prov = requireProvider(providerId);
        String action = req.getAction().trim().toUpperCase(Locale.ROOT);
        int created = 0;
        int updated = 0;
        int deleted = 0;
        int skipped = 0;

        switch (action) {
            case "UPSERT" -> {
                List<AdminSaveVoiceRequest> items = req.getItems() != null ? req.getItems() : List.of();
                Map<String, AiVoice> existingByVoiceId = new LinkedHashMap<>();
                for (AiVoice v : aiVoiceRepository.findByAiProviderIdOrderBySortOrderAscIdAsc(prov.getId())) {
                    existingByVoiceId.put(v.getVoiceId(), v);
                }
                List<AiVoice> toSave = new ArrayList<>();
                int nextSort = existingByVoiceId.size() + 1;
                for (AdminSaveVoiceRequest item : items) {
                    if (item == null || trimOrNull(item.getVoiceId()) == null || trimOrNull(item.getName()) == null) {
                        skipped++;
                        continue;
                    }
                    String vid = item.getVoiceId().trim();
                    AiVoice existing = existingByVoiceId.get(vid);
                    boolean isNew = (existing == null);
                    AiVoice entity = isNew
                            ? AiVoice.builder().aiProvider(prov).voiceId(vid).source("MANUAL").sortOrder(nextSort++).build()
                            : existing;
                    entity.setName(truncate(item.getName().trim(), 200));
                    if (item.getLanguage() != null) entity.setLanguage(truncateNullable(trimOrNull(item.getLanguage()), 50));
                    if (item.getGender() != null) entity.setGender(truncateNullable(trimOrNull(item.getGender()), 50));
                    if (item.getAge() != null) entity.setAge(truncateNullable(trimOrNull(item.getAge()), 50));
                    if (item.getCategory() != null) entity.setCategory(truncateNullable(trimOrNull(item.getCategory()), 100));
                    if (item.getTag() != null) entity.setTag(truncateNullable(trimOrNull(item.getTag()), 300));
                    if (item.getDescription() != null) entity.setDescription(trimOrNull(item.getDescription()));

                    String pUrl = trimOrNull(item.getPreviewUrl());
                    if (pUrl != null) {
                        entity.setPreviewUrl(truncateNullable(pUrl, 600));
                    }
                    String pImg = trimOrNull(item.getPreviewImageUrl());
                    if (pImg != null) {
                        entity.setPreviewImageUrl(truncateNullable(pImg, 600));
                    } else if (entity.getPreviewImageUrl() == null && VoiceService.isImageUrl(pUrl)) {
                        entity.setPreviewImageUrl(truncateNullable(pUrl, 600));
                    }

                    if (item.getDefaultSpeed() != null) entity.setDefaultSpeed(item.getDefaultSpeed());
                    if (item.getDefaultPitch() != null) entity.setDefaultPitch(item.getDefaultPitch());
                    if (item.getIsDefault() != null) entity.setIsDefault(item.getIsDefault());
                    if (item.getIsActive() != null) entity.setIsActive(item.getIsActive());
                    if (item.getSortOrder() != null) entity.setSortOrder(item.getSortOrder());

                    existingByVoiceId.put(vid, entity);
                    toSave.add(entity);
                    if (isNew) created++; else updated++;
                }
                if (!toSave.isEmpty()) {
                    aiVoiceRepository.saveAll(toSave);
                }
            }
            case "DELETE" -> {
                List<Long> ids = req.getIds() != null ? req.getIds() : List.of();
                if (!ids.isEmpty()) {
                    List<AiVoice> targets = aiVoiceRepository.findAllById(ids).stream()
                            .filter(v -> v.getProviderId().equalsIgnoreCase(prov.getId()))
                            .toList();
                    deleted = targets.size();
                    skipped = ids.size() - deleted;
                    if (!targets.isEmpty()) {
                        aiVoiceRepository.deleteAll(targets);
                    }
                }
            }
            case "TOGGLE_ACTIVE" -> {
                List<Long> ids = req.getIds() != null ? req.getIds() : List.of();
                boolean activeFlag = !Boolean.FALSE.equals(req.getIsActive());
                List<AiVoice> targets = aiVoiceRepository.findAllById(ids).stream()
                        .filter(v -> v.getProviderId().equalsIgnoreCase(prov.getId()))
                        .toList();
                for (AiVoice v : targets) {
                    v.setIsActive(activeFlag);
                    updated++;
                }
                skipped = Math.max(0, ids.size() - updated);
                if (!targets.isEmpty()) {
                    aiVoiceRepository.saveAll(targets);
                }
            }
            case "SET_DEFAULT" -> {
                List<Long> ids = req.getIds() != null ? req.getIds() : List.of();
                boolean defFlag = !Boolean.FALSE.equals(req.getIsDefault());
                List<AiVoice> targets = aiVoiceRepository.findAllById(ids).stream()
                        .filter(v -> v.getProviderId().equalsIgnoreCase(prov.getId()))
                        .toList();
                for (AiVoice v : targets) {
                    v.setIsDefault(defFlag);
                    updated++;
                }
                skipped = Math.max(0, ids.size() - updated);
                if (!targets.isEmpty()) {
                    aiVoiceRepository.saveAll(targets);
                }
            }
            default -> throw new IllegalArgumentException("Thao tác bulk không hợp lệ: " + action);
        }

        return AdminBulkVoicesResponse.builder()
                .created(created)
                .updated(updated)
                .deleted(deleted)
                .skipped(skipped)
                .build();
    }

    @Transactional
    public AdminSyncVoicesResponse syncVoicesFromEndpoint(String providerId, AdminSyncVoicesRequest req) {
        AiProvider prov = requireProvider(providerId);
        String targetUrl = trimOrNull(req.getEndpointUrl());
        if (targetUrl == null) {
            targetUrl = trimOrNull(prov.getVoiceSyncUrl());
        }
        if (targetUrl == null) {
            throw new IllegalArgumentException("Vui lòng nhập URL endpoint để đồng bộ giọng đọc.");
        }
        URI uri = validateHttpUri(targetUrl);
        boolean isPost = "POST".equalsIgnoreCase(trimOrNull(req.getHttpMethod()));
        if (!isPost) {
            uri = withVoiceListParams(uri, prov.getId(), req);
        }

        String apiKey = trimOrNull(req.getApiKey());
        if (apiKey == null) {
            apiKey = trimOrNull(prov.getVoiceSyncApiKeyEncrypted());
        }

        // Persist sync config on provider for 1-click re-sync later
        prov.setVoiceSyncUrl(truncate(targetUrl, 500));
        if (trimOrNull(req.getApiKey()) != null) {
            prov.setVoiceSyncApiKeyEncrypted(truncate(req.getApiKey().trim(), 500));
        }
        aiProviderRepository.save(prov);

        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        if (apiKey != null && !apiKey.isBlank()) {
            headers.setBearerAuth(apiKey);
        }
        if (trimOrNull(req.getHeadersJson()) != null) {
            try {
                Map<String, String> customHeaders = objectMapper.readValue(
                        req.getHeadersJson(), new TypeReference<Map<String, String>>() {});
                for (Map.Entry<String, String> e : customHeaders.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null) {
                        headers.set(e.getKey(), apiKey != null ? e.getValue().replace("{{API_KEY}}", apiKey) : e.getValue());
                    }
                }
            } catch (Exception ex) {
                throw new IllegalArgumentException("Headers JSON không hợp lệ: " + ex.getMessage());
            }
        }

        HttpMethod method = isPost ? HttpMethod.POST : HttpMethod.GET;
        String reqBody = method == HttpMethod.POST ? trimOrNull(req.getRequestBodyJson()) : null;
        if (method == HttpMethod.POST && !headers.containsKey(HttpHeaders.CONTENT_TYPE)) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }

        ResponseEntity<String> resp = restTemplate.exchange(uri, method, new HttpEntity<>(reqBody, headers), String.class);
        if (resp.getBody() == null || resp.getBody().isBlank()) {
            throw new IllegalStateException("Endpoint không trả về dữ liệu JSON.");
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(resp.getBody());
        } catch (Exception ex) {
            throw new IllegalArgumentException("Phản hồi từ endpoint không phải JSON hợp lệ: " + ex.getMessage());
        }

        JsonNode arr = extractVoicesArray(root);
        if (arr == null || !arr.isArray()) {
            throw new IllegalArgumentException("Không tìm thấy mảng 'voices', 'data' hoặc mảng JSON gốc trong phản hồi upstream.");
        }

        Map<String, AiVoice> existingByVoiceId = new LinkedHashMap<>();
        for (AiVoice v : aiVoiceRepository.findByAiProviderIdOrderBySortOrderAscIdAsc(prov.getId())) {
            existingByVoiceId.put(v.getVoiceId(), v);
        }

        boolean markDefault = Boolean.TRUE.equals(req.getMarkAsDefault());
        boolean replaceExisting = Boolean.TRUE.equals(req.getReplaceExisting());
        int fetchedCount = 0;
        int createdCount = 0;
        int updatedCount = 0;
        int skippedCount = 0;
        int sortIdx = 1;
        Set<String> seenVoiceIds = new LinkedHashSet<>();
        List<AiVoice> toSave = new ArrayList<>();

        for (JsonNode item : arr) {
            fetchedCount++;
            String vid = firstNonBlank(item, "voice_id", "voiceId", "id", "code");
            String vname = firstNonBlank(item, "name", "display_name", "displayName", "title");
            if (vid == null || vid.isBlank()) {
                skippedCount++;
                continue;
            }
            vid = truncate(vid.trim(), 150);
            if (!seenVoiceIds.add(vid)) {
                skippedCount++;
                continue;
            }

            AiVoice existing = existingByVoiceId.get(vid);
            boolean isNew = (existing == null);
            AiVoice entity = isNew
                    ? AiVoice.builder().aiProvider(prov).voiceId(vid).build()
                    : existing;

            entity.setName(truncate(vname != null ? vname : vid, 200));
            String lang = firstNonBlank(item, "language", "languageCode", "lang", "locale");
            if (lang == null) lang = trimOrNull(req.getDefaultLanguage());
            String gender = firstNonBlank(item, "gender", "sex");
            if (gender == null) gender = trimOrNull(req.getDefaultGender());
            String age = firstNonBlank(item, "age");
            if (age == null) age = trimOrNull(req.getDefaultAge());
            String cat = firstNonBlank(item, "category", "use_case", "useCase", "accent", "style");
            if (cat == null) cat = trimOrNull(req.getDefaultCategory());

            String rawPreview = firstNonBlank(item, "preview_url", "previewUrl", "sample_url", "sampleUrl", "audio_url", "audioUrl");
            String rawImg = firstNonBlank(item, "preview_image_url", "previewImageUrl", "avatar_url", "avatarUrl", "image_url", "imageUrl", "thumbnail_url", "thumbnailUrl", "cover_url");
            if (rawImg == null && VoiceService.isImageUrl(rawPreview)) {
                rawImg = rawPreview;
            }

            String desc = firstNonBlank(item, "description", "bio", "summary");
            String tag = buildSyncedTag(gender, lang, cat, desc);

            if (lang != null) entity.setLanguage(truncate(lang, 50));
            if (gender != null) entity.setGender(truncate(gender, 50));
            if (age != null) entity.setAge(truncate(age, 50));
            if (cat != null) entity.setCategory(truncate(cat, 100));
            if (!tag.isBlank()) entity.setTag(truncate(tag, 300));
            if (desc != null) entity.setDescription(desc);
            if (rawPreview != null) entity.setPreviewUrl(truncate(rawPreview, 600));
            if (rawImg != null) entity.setPreviewImageUrl(truncate(rawImg, 600));

            entity.setIsActive(true);
            entity.setSource("SYNCED");
            if (markDefault) {
                entity.setIsDefault(true);
            }
            entity.setSortOrder(sortIdx++);
            toSave.add(entity);
            if (isNew) createdCount++; else updatedCount++;
        }

        if (replaceExisting && !seenVoiceIds.isEmpty()) {
            List<AiVoice> deactivated = new ArrayList<>();
            for (AiVoice old : existingByVoiceId.values()) {
                if (!seenVoiceIds.contains(old.getVoiceId()) && Boolean.TRUE.equals(old.getIsActive())) {
                    old.setIsActive(false);
                    deactivated.add(old);
                }
            }
            if (!deactivated.isEmpty()) {
                aiVoiceRepository.saveAll(deactivated);
            }
        }

        List<AiVoice> saved = toSave.isEmpty() ? List.of() : aiVoiceRepository.saveAll(toSave);
        return AdminSyncVoicesResponse.builder()
                .providerId(prov.getId())
                .sourceUrl(uri.toString())
                .fetchedCount(fetchedCount)
                .createdCount(createdCount)
                .updatedCount(updatedCount)
                .skippedCount(skippedCount)
                .voices(saved.stream().map(AdminVoiceService::toDto).toList())
                .build();
    }

    private AiProvider requireProvider(String providerId) {
        String cleanId = VoiceService.normalizeProviderId(providerId);
        return aiProviderRepository.findById(cleanId)
                .orElseThrow(() -> new ResourceNotFoundException("AiProvider", "id", cleanId));
    }

    private static JsonNode extractVoicesArray(JsonNode root) {
        if (root == null) return null;
        if (root.isArray()) return root;
        for (String key : List.of("voices", "items", "results", "data")) {
            if (root.has(key)) {
                JsonNode candidate = root.get(key);
                if (candidate.isArray()) return candidate;
                if (candidate.isObject()) {
                    JsonNode nested = extractVoicesArray(candidate);
                    if (nested != null) return nested;
                }
            }
        }
        return null;
    }

    private static URI withVoiceListParams(URI base, String providerId, AdminSyncVoicesRequest req) {
        String rawQuery = base.getRawQuery();
        StringJoiner query = new StringJoiner("&");
        if (rawQuery != null && !rawQuery.isEmpty()) {
            query.add(rawQuery);
        }
        if (!hasQueryParameter(rawQuery, "provider")) {
            query.add("provider=" + URLEncoder.encode(providerId, StandardCharsets.UTF_8));
        }
        if (req.getAll() != null) {
            query.add("all=" + (req.getAll() ? 1 : 0));
        }
        if (req.getPage() != null) {
            query.add("page=" + req.getPage());
        }
        if (req.getPageSize() != null) {
            query.add("page_size=" + req.getPageSize());
        }
        String search = trimOrNull(req.getSearch());
        if (search != null) {
            query.add("search=" + URLEncoder.encode(search, StandardCharsets.UTF_8));
        }
        try {
            return new URI(base.getScheme(), base.getRawAuthority(), base.getRawPath(), query.toString(), base.getRawFragment());
        } catch (URISyntaxException ex) {
            throw new IllegalArgumentException("URL đồng bộ không hợp lệ: " + ex.getMessage());
        }
    }

    private static boolean hasQueryParameter(String rawQuery, String name) {
        if (rawQuery == null) {
            return false;
        }
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            if (name.equals(eq < 0 ? pair : pair.substring(0, eq))) {
                return true;
            }
        }
        return false;
    }

    private static URI validateHttpUri(String raw) {
        URI uri = URI.create(raw.trim());
        String scheme = uri.getScheme();
        if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) || uri.getHost() == null) {
            throw new IllegalArgumentException("URL đồng bộ phải là http:// hoặc https:// hợp lệ");
        }
        return uri;
    }

    private static AdminVoiceDto toDto(AiVoice v) {
        return AdminVoiceDto.builder()
                .id(v.getId())
                .providerId(v.getProviderId())
                .voiceId(v.getVoiceId())
                .name(v.getName())
                .language(v.getLanguage())
                .gender(v.getGender())
                .age(v.getAge())
                .category(v.getCategory())
                .tag(v.getTag())
                .description(v.getDescription())
                .previewUrl(v.getPreviewUrl())
                .previewImageUrl(v.getPreviewImageUrl())
                .defaultSpeed(v.getDefaultSpeed())
                .defaultPitch(v.getDefaultPitch())
                .isDefault(v.getIsDefault())
                .isActive(v.getIsActive())
                .sortOrder(v.getSortOrder())
                .source(v.getSource())
                .createdAt(v.getCreatedAt())
                .updatedAt(v.getUpdatedAt())
                .build();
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

    private static String buildSyncedTag(String gender, String lang, String cat, String desc) {
        List<String> parts = new ArrayList<>();
        if (gender != null && !gender.isBlank()) parts.add(gender);
        if (lang != null && !lang.isBlank()) parts.add(lang.toUpperCase(Locale.ROOT));
        if (cat != null && !cat.isBlank()) parts.add(cat);
        if (parts.isEmpty() && desc != null) return desc;
        return String.join(" · ", parts);
    }

    private static String trimOrNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String truncateNullable(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
