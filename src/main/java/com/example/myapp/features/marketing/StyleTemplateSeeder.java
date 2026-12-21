package com.example.myapp.features.marketing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Idempotently seeds built-in /studio/phongcach styles from classpath:seed/phongcach-styles.json
 * on application startup without overwriting Admin-edited system prompts or custom styles.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class StyleTemplateSeeder {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final StyleTemplateRepository styleTemplateRepository;

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void seedBuiltinStylesIfMissing() {
        List<SeedEntry> seeds = loadSeedEntries();
        if (seeds.isEmpty()) return;

        int added = 0;
        for (SeedEntry s : seeds) {
            if (s.styleCode() == null || s.styleCode().isBlank()
                    || styleTemplateRepository.existsByStyleCode(s.styleCode())) {
                continue;
            }
            StyleTemplate entity = StyleTemplate.builder()
                    .styleCode(s.styleCode())
                    .name(s.name())
                    .nameEn(s.nameEn())
                    .blurb(s.blurb())
                    .blurbEn(s.blurbEn())
                    .category(s.category())
                    .genre(s.genre())
                    .genreEn(s.genreEn())
                    .techniquesJson(s.techniquesJson())
                    .thumbnailUrl(s.thumbnailUrl())
                    .systemPrompt(s.systemPrompt())
                    .isBuiltin(true)
                    .isActive(true)
                    .displayOrder(s.displayOrder())
                    .build();
            styleTemplateRepository.save(entity);
            added++;
        }
        if (added > 0) {
            log.info("Seeded {} built-in /studio/phongcach style templates into PostgreSQL", added);
        }
    }

    public static SeedEntry findSeedByCode(String styleCode) {
        if (styleCode == null || styleCode.isBlank()) return null;
        for (SeedEntry s : loadSeedEntries()) {
            if (styleCode.trim().equalsIgnoreCase(s.styleCode())) {
                return s;
            }
        }
        return null;
    }

    public record SeedEntry(
            String styleCode,
            String name,
            String nameEn,
            String blurb,
            String blurbEn,
            String category,
            String genre,
            String genreEn,
            String techniquesJson,
            String thumbnailUrl,
            String systemPrompt,
            int displayOrder
    ) {}

    public static List<SeedEntry> loadSeedEntries() {
        ClassPathResource res = new ClassPathResource("seed/phongcach-styles.json");
        if (!res.exists()) return List.of();
        try (InputStream is = res.getInputStream()) {
            JsonNode root = MAPPER.readTree(is);
            if (!root.isArray()) return List.of();
            List<SeedEntry> list = new ArrayList<>();
            for (JsonNode n : root) {
                String code = n.path("styleCode").asText("").trim();
                String name = n.path("name").asText("").trim();
                if (code.isBlank() || name.isBlank()) continue;
                String techJson = n.has("techniques") ? MAPPER.writeValueAsString(n.get("techniques")) : "[]";
                list.add(new SeedEntry(
                        code,
                        name,
                        textOrNull(n, "nameEn"),
                        n.path("blurb").asText(""),
                        textOrNull(n, "blurbEn"),
                        n.path("category").asText("faceless"),
                        n.path("genre").asText(""),
                        textOrNull(n, "genreEn"),
                        techJson,
                        textOrNull(n, "thumbnailUrl"),
                        n.path("systemPrompt").asText(""),
                        n.path("displayOrder").asInt(1000)
                ));
            }
            return list;
        } catch (Exception ex) {
            log.warn("Failed loading phongcach-styles.json seed: {}", ex.getMessage());
            return List.of();
        }
    }

    private static String textOrNull(JsonNode node, String field) {
        if (!node.hasNonNull(field)) return null;
        String t = node.get(field).asText("").trim();
        return t.isBlank() ? null : t;
    }
}
