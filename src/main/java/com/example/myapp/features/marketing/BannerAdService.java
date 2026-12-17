package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.gateway.AiCapabilityRepository;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.generator.dto.CreateImageJobRequest;
import com.example.myapp.features.marketing.dto.BannerBriefResultDto;
import com.example.myapp.features.marketing.dto.BannerGenerateImageRequest;
import com.example.myapp.features.marketing.dto.BannerRunRequest;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.features.script.ScriptLlmClient;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class BannerAdService {

    private final MarketingConfigService configService;
    private final WorkspaceRunService workspaceRunService;
    private final MarketingLlmHelper llmHelper;
    private final AiJobService aiJobService;
    private final AiCapabilityRepository aiCapabilityRepository;

    private static final String BASE_BANNER_SYSTEM_PROMPT = """
            Bạn là Giám đốc Sáng tạo Quảng cáo (Performance Creative Director) & Copywriter chuyên nghiệp tại Việt Nam.
            Nhiệm vụ: Phân tích thông tin sản phẩm, tên Brand/Shop và ghi chú chiến dịch để đề xuất bộ nội dung banner quảng cáo hoàn chỉnh.
            Hãy trả về DUY NHẤT một JSON object hợp lệ (không bọc ```):
            {
              "caption": "Nội dung bài đăng bán hàng hấp dẫn bằng tiếng Việt có dấu, bố cục rõ ràng, điểm nhấn ưu đãi/giá trị, CTA thuyết phục (80-180 từ)",
              "hashtags": ["#Tag1", "#Tag2", "#Tag3", "#Tag4", "#Tag5"],
              "visualDesignPrompt": "Detailed English commercial infographic poster prompt describing layout hierarchy, product focal centerpiece, clean typography callout badges, cohesive brand palette, crisp studio lighting, modern Vietnamese e-commerce banner aesthetic"
            }
            """;

    public static String buildBannerSystemPrompt(String extraDirective) {
        if (extraDirective == null || extraDirective.isBlank()) {
            return BASE_BANNER_SYSTEM_PROMPT;
        }
        return BASE_BANNER_SYSTEM_PROMPT
                + "\nChỉ dẫn bổ sung từ Quản trị viên:\n"
                + extraDirective.trim();
    }

    public WorkspaceRunDto startBannerBriefRun(User user, BannerRunRequest request) {
        String product = request.getProduct().trim();
        String brand = request.getBrand().trim();
        String notes = request.getNotes() != null ? request.getNotes().trim() : "";

        MarketingFeatureConfig cfg = configService.getOrCreateConfig();
        if (Boolean.FALSE.equals(cfg.getBannerIsActive())) {
            throw new IllegalArgumentException("Tính năng AI Banner Quảng Cáo hiện đang tạm bảo trì bởi Quản trị viên.");
        }
        try {
            llmHelper.getBannerLlmConfig(2048);
        } catch (IllegalStateException ex) {
            throw new IllegalArgumentException(ex.getMessage(), ex);
        }

        BigDecimal cost = cfg.getBannerBriefCost() != null ? cfg.getBannerBriefCost() : new BigDecimal("500.00");
        String systemPrompt = buildBannerSystemPrompt(cfg.getBannerSystemPromptExtra());

        Map<String, Object> inputMap = new LinkedHashMap<>();
        inputMap.put("product", product);
        inputMap.put("brand", brand);
        inputMap.put("notes", notes);

        return workspaceRunService.startAsyncRun(user, "banner", "ban", cost, inputMap, progress -> {
            progress.updateStage("writing", null);
            StringBuilder userMsg = new StringBuilder();
            userMsg.append("Thông tin brief banner quảng cáo:\n");
            userMsg.append("- Sản phẩm: ").append(product).append("\n");
            userMsg.append("- Brand / Shop: ").append(brand).append("\n");
            if (!notes.isBlank()) {
                userMsg.append("- Mô tả & ưu đãi thêm: ").append(notes).append("\n");
            }
            userMsg.append("\nHãy tạo caption đăng bài thuyết phục, hashtag liên quan và prompt thiết kế ảnh banner infographic sắc nét.");

            ScriptLlmClient.RawCompletionResult raw = llmHelper.completeBanner(
                    systemPrompt,
                    userMsg.toString(),
                    product + " | " + brand,
                    "vi",
                    2048
            );

            progress.updateStage("checking", raw.text());
            JsonNode root = llmHelper.parseJsonResult(raw.text());
            String caption = "";
            List<String> hashtags = new ArrayList<>();
            String visualPrompt = "";

            if (root != null) {
                caption = root.path("caption").asText("").trim();
                visualPrompt = root.path("visualDesignPrompt").asText("").trim();
                JsonNode tagsNode = root.path("hashtags");
                if (tagsNode.isArray()) {
                    for (JsonNode n : tagsNode) {
                        String tag = n.asText("").trim();
                        if (!tag.isBlank()) {
                            hashtags.add(tag.startsWith("#") ? tag : "#" + tag.replaceAll("\\s+", ""));
                        }
                    }
                }
            }

            if (caption.isBlank()) {
                caption = raw.text() != null ? raw.text().trim() : "";
            }
            if (hashtags.isEmpty()) {
                String cleanBrandTag = brand.replaceAll("[^\\p{L}\\p{N}]", "");
                if (!cleanBrandTag.isBlank()) hashtags.add("#" + cleanBrandTag);
                hashtags.add("#BannerQuangCao");
                hashtags.add("#UuDaiHot");
            }
            if (visualPrompt.isBlank()) {
                visualPrompt = buildFallbackVisualPrompt(product, brand, notes, caption);
            }

            String draftId = "bandraft_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
            return BannerBriefResultDto.builder()
                    .draftId(draftId)
                    .product(product)
                    .brand(brand)
                    .notes(notes)
                    .caption(caption)
                    .hashtags(hashtags)
                    .visualDesignPrompt(visualPrompt)
                    .sources(raw.sources() != null ? raw.sources() : Collections.emptyList())
                    .costCredits(cost)
                    .build();
        });
    }

    public AiJobResponse generateBannerImage(User user, BannerGenerateImageRequest request) {
        MarketingFeatureConfig cfg = configService.getOrCreateConfig();
        if (Boolean.FALSE.equals(cfg.getBannerIsActive())) {
            throw new IllegalArgumentException("Tính năng AI Banner Quảng Cáo hiện đang tạm bảo trì bởi Quản trị viên.");
        }
        String modelId = request.getModelId().trim();
        List<String> refs = request.getReferenceImages() != null
                ? request.getReferenceImages().stream().filter(s -> s != null && !s.isBlank()).toList()
                : Collections.emptyList();

        boolean supportsI2i = aiCapabilityRepository.findByModelIdAndIsActiveTrue(modelId).stream()
                .anyMatch(c -> "i2i".equalsIgnoreCase(c.getCapabilityCode()) || "image-to-image".equalsIgnoreCase(c.getCapabilityCode()));

        String mode = (supportsI2i && !refs.isEmpty()) ? "i2i" : "t2i";
        List<String> effectiveRefs = "i2i".equals(mode) ? refs : Collections.emptyList();

        String assembledPrompt = buildFinalBannerPrompt(request);
        CreateImageJobRequest jobReq = CreateImageJobRequest.builder()
                .model(modelId)
                .mode(mode)
                .prompt(assembledPrompt)
                .resolution(request.getResolution() != null && !request.getResolution().isBlank() ? request.getResolution() : "1k")
                .aspectRatio(request.getAspectRatio() != null && !request.getAspectRatio().isBlank() ? request.getAspectRatio() : "3:4")
                .projectId(request.getProjectId())
                .referenceImages(effectiveRefs)
                .build();

        return aiJobService.createImageJob(user, jobReq);
    }

    public List<AiJobResponse> getQueue(User user, int limit) {
        return aiJobService.getQueue(user, "IMAGE", limit);
    }

    private String buildFinalBannerPrompt(BannerGenerateImageRequest req) {
        if (req.getVisualDesignPrompt() != null && !req.getVisualDesignPrompt().isBlank()) {
            StringBuilder sb = new StringBuilder(req.getVisualDesignPrompt().trim());
            if (req.getBrand() != null && !req.getBrand().isBlank()) {
                sb.append(" Brand name badge: ").append(req.getBrand().trim()).append(".");
            }
            if (req.getNotes() != null && !req.getNotes().isBlank()) {
                sb.append(" Key offer highlight: ").append(req.getNotes().trim()).append(".");
            }
            return sb.toString();
        }
        return buildFallbackVisualPrompt(req.getProduct(), req.getBrand(), req.getNotes(), req.getCaptionText());
    }

    private String buildFallbackVisualPrompt(String product, String brand, String notes, String caption) {
        String p = product != null && !product.isBlank() ? product.trim() : "Featured product";
        String b = brand != null && !brand.isBlank() ? brand.trim() : "Brand";
        StringBuilder sb = new StringBuilder();
        sb.append("Design a high-converting Vietnamese commercial advertising infographic poster for ")
                .append(p).append(" by ").append(b)
                .append(". Clean structured grid, crisp studio lighting, bold readable Vietnamese headline, badge callouts, and faithful product visual.");
        if (notes != null && !notes.isBlank()) {
            sb.append(" Campaign details: ").append(notes.trim()).append(".");
        }
        if (caption != null && !caption.isBlank()) {
            String snippet = caption.length() > 180 ? caption.substring(0, 180) : caption;
            sb.append(" Context copy (keep on-poster text short): ").append(snippet);
        }
        return sb.toString();
    }
}
