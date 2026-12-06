package com.example.myapp.features.sales;

import com.example.myapp.features.sales.dto.CreateSalesStoryboardRequest;
import com.example.myapp.features.sales.dto.SalesSceneDto;

import java.util.*;

/**
 * Prompt templates, style directives, and fallback storyboard synthesis for Video Bán Hàng AI.
 */
public final class SalesPromptCatalog {

    private static final Map<String, String> STYLE_DESCRIPTIONS = Map.of(
            "ugc-review", "UGC Review — Người thật cầm sản phẩm, hook trải nghiệm cá nhân gần gũi",
            "pov", "POV — Góc nhìn thứ nhất, chỉ tay thao tác sản phẩm chân thực",
            "unboxing", "Unboxing — Mở hộp, bóc seal chậm rãi, cảm xúc hào hứng",
            "demo", "Demo sản phẩm — Cận chi tiết, mỗi cảnh chứng minh một công dụng thật",
            "review-shop", "Review Shop — Chủ shop nói trực tiếp trước camera, giọng tự tin uy tín",
            "tiktok-shop-review", "TikTok Shop Review — Affiliate waist-up năng lượng cao, nhấn CTA giỏ góc trái"
    );

    private static final Map<String, String> TEMPLATE_TITLES = Map.ofEntries(
            Map.entry("hook-sp-benefit-cta", "Hook → SP → Lợi ích → CTA"),
            Map.entry("ugc-review", "UGC Review thật"),
            Map.entry("problem-solution", "Vấn đề → Giải pháp"),
            Map.entry("luxury-macro-hero", "Luxury Macro Hero"),
            Map.entry("liquid-pour", "Đổ chất lỏng chậm"),
            Map.entry("unboxing-asmr", "Unboxing ASMR"),
            Map.entry("before-after", "Before / After"),
            Map.entry("tech-orbit", "Tech Orbit Reveal"),
            Map.entry("lifestyle-brand", "Lifestyle thương hiệu"),
            Map.entry("founder-story", "Founder kể chuyện"),
            Map.entry("pov-tiktok-shop", "POV TikTok Shop"),
            Map.entry("tiktok-shop-review", "TikTok Shop Review"),
            Map.entry("product-demo", "Demo công dụng"),
            Map.entry("showroom-tour", "Showroom cửa hàng")
    );

    private static final Map<String, String> VOICE_DESCRIPTIONS = Map.of(
            "nu-mien-bac", "Nữ miền Bắc — giọng truyền cảm, rõ chữ, tự nhiên",
            "nu-mien-nam", "Nữ miền Nam — giọng trẻ trung, thân thiện, gần gũi",
            "nam-mien-bac", "Nam miền Bắc — giọng đĩnh đạc, tin cậy",
            "nam-mien-nam", "Nam miền Nam — giọng năng động, hào hứng"
    );

    private SalesPromptCatalog() {
    }

    public static String resolveTemplateTitle(String templateId) {
        return TEMPLATE_TITLES.getOrDefault(
                templateId != null ? templateId.trim() : "",
                "Hook → SP → Lợi ích → CTA"
        );
    }

    public static String resolveStyleLabel(String scriptStyle) {
        return STYLE_DESCRIPTIONS.getOrDefault(
                scriptStyle != null ? scriptStyle.trim() : "",
                STYLE_DESCRIPTIONS.get("ugc-review")
        );
    }

    public static String resolveVoiceLabel(String voiceId) {
        return VOICE_DESCRIPTIONS.getOrDefault(
                voiceId != null ? voiceId.trim() : "",
                VOICE_DESCRIPTIONS.get("nu-mien-bac")
        );
    }

    public static String buildSystemPrompt() {
        return """
                Bạn là Đạo diễn Video Marketing & Chuyên gia Kịch bản TMĐT (TikTok Shop, Shopee Video, Reels).
                Hãy phân tích thông tin sản phẩm và trả về DUY NHẤT một JSON object hợp lệ (không bọc markdown ```):
                {
                  "hookHeadline": "Câu hook ngắn 6-12 từ thu hút trong 3 giây đầu",
                  "scenes": [
                    {
                      "sceneNumber": 1,
                      "title": "Tên ngắn của cảnh",
                      "visualPrompt": "Prompt tiếng Anh chi tiết mô tả chuyển động, ánh sáng, sản phẩm giữ nguyên hình dáng từ ảnh tham chiếu, phông nền, biểu cảm để gửi model tạo video AI",
                      "voiceoverText": "Lời thoại tiếng Việt tự nhiên đúng phong cách & giọng đọc",
                      "onScreenText": "Text hiển thị ngắn 3-7 từ trên khung hình",
                      "cameraDirection": "Góc máy và chuyển động camera (ví dụ: Close-up 50mm slow push-in)",
                      "durationSeconds": 10
                    }
                  ]
                }
                QUY TẮC BẮT BUỘC:
                1. Nếu giá bán, giá gốc và lợi ích (USP) đều bị bỏ trống: TUYỆT ĐỐI KHÔNG tự bịa số liệu giá, phần trăm giảm giá, freeship hay lượt đánh giá.
                2. Trả về đúng số lượng phần tử trong mảng scenes bằng sceneCount được yêu cầu.
                3. Mỗi visualPrompt viết bằng tiếng Anh súc tích (40-75 từ), giàu tính điện ảnh, nhấn mạnh giữ đúng ngoại hình sản phẩm từ ảnh tham chiếu.
                4. Mỗi voiceoverText viết bằng tiếng Việt tự nhiên (1-3 câu ngắn), khớp thời lượng cảnh, không dùng ký tự markdown.
                """;
    }

    public static String buildUserPrompt(CreateSalesStoryboardRequest req, int targetSeconds) {
        StringBuilder sb = new StringBuilder();
        sb.append("Thông tin chiến dịch Video Bán Hàng:\n");
        sb.append("- Tên sản phẩm: ").append(nonBlankOrDefault(req.getProductName(), "Sản phẩm từ ảnh tham chiếu")).append("\n");
        if (req.getProductUrl() != null && !req.getProductUrl().isBlank()) {
            sb.append("- Link sản phẩm: ").append(req.getProductUrl().trim()).append("\n");
        }
        sb.append("- Số ảnh sản phẩm tham chiếu: ").append(req.getProductImages() != null ? req.getProductImages().size() : 0).append("\n");
        sb.append("- Số ảnh mẫu/bối cảnh kèm theo: ").append(req.getContextImages() != null ? req.getContextImages().size() : 0).append("\n");

        boolean hasSalesInfo = isNotBlank(req.getSellingPrice()) || isNotBlank(req.getOriginalPrice()) || isNotBlank(req.getUspText());
        if (hasSalesInfo) {
            if (isNotBlank(req.getSellingPrice())) {
                sb.append("- Giá bán hiện tại: ").append(req.getSellingPrice().trim()).append("đ\n");
            }
            if (isNotBlank(req.getOriginalPrice())) {
                sb.append("- Giá gốc trước ưu đãi: ").append(req.getOriginalPrice().trim()).append("đ\n");
            }
            if (isNotBlank(req.getUspText())) {
                sb.append("- Lợi ích chính (USP):\n").append(req.getUspText().trim()).append("\n");
            }
        } else {
            sb.append("- Thông tin bán hàng: Không cung cấp giá hoặc USP -> TUYỆT ĐỐI không nhắc giá, giảm giá, review ảo.\n");
        }

        sb.append("- Phong cách kịch bản: ").append(resolveStyleLabel(req.getScriptStyle())).append("\n");
        sb.append("- Mẫu khung cảnh (Template): ").append(resolveTemplateTitle(req.getTemplateId())).append("\n");
        sb.append("- Số cảnh cần xuất (sceneCount): ").append(req.getSceneCount() != null ? req.getSceneCount() : 1).append("\n");
        sb.append("- Thời lượng mỗi cảnh: ").append(targetSeconds).append(" giây\n");
        sb.append("- Tỉ lệ khung hình: ").append(nonBlankOrDefault(req.getAspectRatio(), "9:16")).append("\n");
        sb.append("- Giọng đọc mong muốn: ").append(resolveVoiceLabel(req.getVoiceId())).append("\n");
        return sb.toString();
    }

    public static List<SalesSceneDto> buildFallbackScenes(
            CreateSalesStoryboardRequest req,
            int sceneCount,
            int perSceneSeconds,
            List<String> combinedRefs
    ) {
        String product = nonBlankOrDefault(req.getProductName(), "sản phẩm nổi bật");
        String templateTitle = resolveTemplateTitle(req.getTemplateId());
        String style = req.getScriptStyle() != null ? req.getScriptStyle() : "ugc-review";
        String firstUsp = extractFirstLine(req.getUspText());
        boolean hasPrice = isNotBlank(req.getSellingPrice());

        List<SalesSceneDto> scenes = new ArrayList<>();
        if (sceneCount == 1) {
            StringBuilder vo = new StringBuilder();
            vo.append("Mọi người đang tìm ").append(product).append(" dùng hằng ngày thì xem hết clip này nha. ");
            if (firstUsp != null) {
                vo.append("Điểm ăn tiền nhất là ").append(firstUsp).append(". ");
            }
            if (hasPrice) {
                vo.append("Giá chỉ ").append(req.getSellingPrice().trim()).append("đ, ");
            }
            vo.append("bấm xem ngay ở giỏ hàng góc trái nhé!");

            scenes.add(SalesSceneDto.builder()
                    .sceneNumber(1)
                    .title(templateTitle)
                    .visualPrompt(buildSceneVisualPrompt(style, product,
                            "Multi-shot vertical commercial keeping exact product appearance from reference image, opening 3s authentic creator hook holding product in natural window light, smooth transition to clean macro detail of texture & packaging, ending with hero product lock-up and warm lifestyle ambiance."))
                    .voiceoverText(vo.toString())
                    .onScreenText(hasPrice ? product + " · " + req.getSellingPrice().trim() + "đ" : product)
                    .cameraDirection("Handheld UGC hook → 50mm macro push-in")
                    .durationSeconds(perSceneSeconds)
                    .referenceImages(combinedRefs)
                    .status("DRAFT")
                    .progress(0)
                    .build());
            return scenes;
        }

        String[][] beats = {
                {"Hook mở đầu 3s", "Dynamic opening hook: subject holds exact product naturally toward camera in soft daylight, expressive engaging gesture", "Thật sự không ngờ " + product + " lại tiện đến vậy luôn á!", "3s đầu gây chú ý"},
                {"Cận cảnh chi tiết", "Ultra-clean 85mm close-up orbit showcasing exact product packaging, surface finish, texture and craftsmanship under rim studio lighting", firstUsp != null ? "Điểm mình thích nhất là " + firstUsp + "." : "Thiết kế và hoàn thiện cực kỳ chỉn chu từng chi tiết.", "Chi tiết nổi bật"},
                {"Trải nghiệm thực tế", "Lifestyle medium shot demonstrating practical everyday use of the exact product in modern minimalist Vietnamese home setting", "Dùng thực tế hằng ngày cảm giác gọn nhẹ và dễ chịu hẳn.", "Trải nghiệm thực tế"},
                {"Chốt CTA chuyển đổi", "Warm hero product shot centered cleanly with balanced negative space in lower corner for cart overlay and clear call-to-action mood", hasPrice ? "Hiện đang có mức giá " + req.getSellingPrice().trim() + "đ, bấm đặt ngay kẻo lỡ nhé!" : "Tham khảo ngay sản phẩm trong giỏ hàng bên dưới nhé!", "Xem ngay hôm nay"}
        };

        for (int i = 0; i < sceneCount; i++) {
            String[] beat = beats[Math.min(i, beats.length - 1)];
            scenes.add(SalesSceneDto.builder()
                    .sceneNumber(i + 1)
                    .title("Cảnh " + (i + 1) + " · " + beat[0])
                    .visualPrompt(buildSceneVisualPrompt(style, product, beat[1]))
                    .voiceoverText(beat[2])
                    .onScreenText(beat[3])
                    .cameraDirection(i == 1 ? "Macro 85mm slow orbit" : "Medium shot smooth dolly")
                    .durationSeconds(perSceneSeconds)
                    .referenceImages(combinedRefs)
                    .status("DRAFT")
                    .progress(0)
                    .build());
        }
        return scenes;
    }

    private static String buildSceneVisualPrompt(String style, String product, String action) {
        String styleHint = switch (style) {
            case "pov" -> "First-person POV camera perspective, clean hands interacting with product, realistic desk setup";
            case "unboxing" -> "Aesthetic unboxing table scene, crisp packaging opening moments, clean soft studio daylight";
            case "demo" -> "Sharp studio product demonstration framing, crisp focus on texture and functional details";
            case "review-shop" -> "Trusted boutique seller presenting product directly to camera in well-lit modern shop";
            case "tiktok-shop-review" -> "High-energy TikTok Shop affiliate waist-up creator shot, bright clean background, engaging eye contact";
            default -> "Authentic lifestyle UGC creator shot, warm natural light, photorealistic commercial color grading";
        };
        return String.format("Commercial ad featuring %s. %s. %s. Crisp 4k realism, zero text artifacts or watermark.", product, styleHint, action);
    }

    private static String extractFirstLine(String text) {
        if (text == null || text.isBlank()) return null;
        for (String line : text.split("\\R")) {
            String trimmed = line.trim().replaceFirst("^[-*•]+\\s*", "");
            if (!trimmed.isBlank()) return trimmed;
        }
        return null;
    }

    private static boolean isNotBlank(String val) {
        return val != null && !val.isBlank();
    }

    private static String nonBlankOrDefault(String val, String fallback) {
        return isNotBlank(val) ? val.trim() : fallback;
    }
}
