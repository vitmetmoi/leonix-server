package com.example.myapp.features.script;

import com.example.myapp.features.script.dto.ScriptStyleDto;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Default narration style catalog and crafted system-prompt builder for LeoNix AI Script Writer.
 */
public final class ScriptStyleCatalog {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public static final String DEFAULT_BASE_SYSTEM_PROMPT = """
            Bạn là biên kịch lời kể chuyên nghiệp cho video kể chuyện và hoạt hình triết lý / phân tích chuyên sâu.
            Nhiệm vụ của bạn là chuyển hóa ý tưởng hoặc câu chuyện thô của người dùng thành một bài lời bình (voiceover narration script) hoàn chỉnh, giàu nhịp điệu nói tự nhiên, sâu sắc và lôi cuốn từ câu đầu tiên đến câu kết.

            QUY TẮC BẮT BUỘC VỀ HÌNH THỨC:
            1. Viết thuần túy lời kể để đọc thu âm (voiceover prose). TUYỆT ĐỐI KHÔNG chèn chỉ dẫn cảnh quay [SCENE], [CẢNH], mô tả hình ảnh, mốc thời gian (00:00), tên nhân vật dẫn chuyện, hay ký hiệu Markdown (#, **, *, dấu gạch đầu dòng).
            2. Chia kịch bản thành khoảng 7 đến 10 đoạn văn mạch lạc, cách nhau bằng một dòng trống (\\n\\n). Độ dài tự nhiên giàu chiều sâu (khoảng 750 - 1.150 từ khi viết tiếng Việt, hoặc tương đương ở ngôn ngữ đích).
            3. Nhịp câu giàu tính khẩu ngữ điện ảnh: kết hợp câu ngắn dứt khoát tạo lực nhấn với các đoạn phân tích sâu, ẩn dụ sắc nét và tối thiểu 2 ví dụ hoặc lát cắt đời sống cụ thể làm điểm tựa cảm xúc.
            4. Kết bài bằng một đúc kết tỉnh táo hoặc một câu hỏi gợi suy ngẫm trực diện với người nghe.
            5. Trả về DUY NHẤT một JSON object hợp lệ đúng cấu trúc sau (không thêm giải thích bên ngoài JSON):
               {"title": "Tiêu đề ngắn gọn, ấn tượng tối đa 140 ký tự", "script": "Toàn bộ lời kể hoàn chỉnh với các đoạn ngăn cách bởi \\n\\n"}
            """;

    private static final List<ScriptStyleDto> BUILTIN_STYLES = List.of(
            ScriptStyleDto.builder()
                    .id("default")
                    .label("Mặc định")
                    .labelEn("Default")
                    .description("Lời kể tự nhiên, rõ ràng, giữ nguyên tinh thần câu chuyện gốc với nhịp dẫn cuốn hút.")
                    .systemPrompt("""
                            PHONG CÁCH KỂ: MẶC ĐỊNH (Tự nhiên & Lôi cuốn)
                            - Mở đầu trực diện vào nghịch lý hoặc điểm chạm cảm xúc cốt lõi của câu chuyện.
                            - Triển khai theo mạch kể gãy gọn, cân bằng giữa kể chuyện truyền cảm và lý giải dễ hiểu.
                            - Giữ giọng điệu chân thành, gần gũi như một người kể chuyện giàu trải nghiệm đang trò chuyện trực tiếp với người xem.
                            """)
                    .build(),
            ScriptStyleDto.builder()
                    .id("mature-truth")
                    .label("Lời kể trưởng thành bóc trần sự thật")
                    .labelEn("Mature narration exposing hard truths")
                    .description("Sắc sảo, trực diện, bóc tách ảo tưởng cảm tính bằng góc nhìn từng trải và ví dụ gai góc.")
                    .systemPrompt("""
                            PHONG CÁCH KỂ: LỜI KỂ TRƯỞNG THÀNH BÓC TRẦN SỰ THẬT
                            - Giọng văn điềm tĩnh, sắc bén, từng trải, không tô hồng cảm xúc hay nói đạo lý sáo rỗng.
                            - Mở đầu bằng một luận điểm mạnh, đi thẳng vào sự thật phũ phàng mà số đông thường né tránh.
                            - Bóc tách bản chất tâm lý, sự trao đổi năng lượng, ranh giới cá nhân và cái giá thực tế thông qua 2-3 tình huống đời thường sống động như lát cắt phim thật.
                            - Không hạ thấp con người một cách cực đoan, mà giúp người nghe tỉnh táo nhận diện quy luật và biết bảo vệ giá trị bản thân.
                            """)
                    .build(),
            ScriptStyleDto.builder()
                    .id("socioeconomic")
                    .label("Phân tích Kinh tế - Xã hội sâu sắc")
                    .labelEn("In-depth socioeconomic analysis")
                    .description("Kết nối câu chuyện cá nhân với động lực kinh tế, hành vi đám đông và cấu trúc xã hội.")
                    .systemPrompt("""
                            PHONG CÁCH KỂ: PHÂN TÍCH KINH TẾ - XÃ HỘI SÂU SẮC
                            - Đặt vấn đề cá nhân vào bức tranh rộng lớn của động lực kinh tế, chi phí cơ hội, cấu trúc lợi ích và tâm lý xã hội.
                            - Giải thích tại sao một hiện tượng tưởng chừng nhỏ bé lại lặp lại có hệ thống trong đời sống hiện đại.
                            - Dùng ngôn ngữ phân tích sắc gọn, logic chặt chẽ nhưng vẫn mượt mà khi đọc thành tiếng, tránh khô khan như báo cáo học thuật.
                            """)
                    .build(),
            ScriptStyleDto.builder()
                    .id("science-knowledge")
                    .label("Khoa học / kiến thức chuyên môn")
                    .labelEn("Science and specialist knowledge")
                    .description("Diễn giải cơ chế tâm lý học, sinh học hoặc khoa học bằng hình ảnh trực quan dễ nhớ.")
                    .systemPrompt("""
                            PHONG CÁCH KỂ: KHOA HỌC / KIẾN THỨC CHUYÊN MÔN
                            - Tiếp cận câu chuyện dưới góc độ cơ chế khoa học, tâm lý học hành vi, thần kinh học hoặc nguyên lý hệ thống.
                            - Biến khái niệm chuyên môn phức tạp thành hình ảnh ẩn dụ trực quan mà người nghe phổ thông có thể hình dung ngay lập tức.
                            - Giọng điệu chuẩn xác, khách quan, kích thích trí tò mò và tôn trọng sự thật kiểm chứng.
                            """)
                    .build(),
            ScriptStyleDto.builder()
                    .id("why-explainer")
                    .label("Phim tài liệu giải thích – Từ nghịch lý đến lời giải")
                    .labelEn("Documentary explainer – From paradox to explanation")
                    .description("Cấu trúc phim tài liệu: đặt nghịch lý kích thích tò mò, bóc từng lớp nguyên nhân và chốt lời giải.")
                    .systemPrompt("""
                            PHONG CÁCH KỂ: PHIM TÀI LIỆU GIẢI THÍCH – TỪ NGHỊCH LÝ ĐẾN LỜI GIẢI
                            - Mở đầu bằng một nghịch lý hoặc câu hỏi đảo ngược trực giác khiến người nghe lập tức muốn biết "Tại sao?".
                            - Dẫn dắt người nghe qua từng tầng manh mối: từ bề mặt hiện tượng, qua lớp nguyên nhân ẩn giấu, đến điểm bùng nổ nhận thức (insight twist).
                            - Kết cấu như một thước phim tài liệu ngắn gọn, nhịp độ tăng dần và khép lại bằng một bức tranh toàn cảnh sáng rõ.
                            """)
                    .build()
    );

    private ScriptStyleCatalog() {
    }

    public static List<ScriptStyleDto> defaultStyles() {
        return BUILTIN_STYLES.stream()
                .map(s -> ScriptStyleDto.builder()
                        .id(s.getId())
                        .label(s.getLabel())
                        .labelEn(s.getLabelEn())
                        .description(s.getDescription())
                        .systemPrompt(s.getSystemPrompt())
                        .build())
                .toList();
    }

    public static String defaultStylesJson() {
        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(defaultStyles());
        } catch (Exception e) {
            return "[]";
        }
    }

    public static List<ScriptStyleDto> parseStylesOrDefault(String json) {
        if (json == null || json.isBlank()) {
            return defaultStyles();
        }
        try {
            List<ScriptStyleDto> parsed = MAPPER.readValue(json, new TypeReference<List<ScriptStyleDto>>() {});
            if (parsed == null || parsed.isEmpty()) {
                return defaultStyles();
            }
            // Merge defaults for any missing built-in entries while preserving admin order/edits
            Map<String, ScriptStyleDto> byId = new LinkedHashMap<>();
            for (ScriptStyleDto style : parsed) {
                if (style.getId() != null && !style.getId().isBlank()) {
                    byId.put(style.getId().trim(), style);
                }
            }
            for (ScriptStyleDto def : defaultStyles()) {
                byId.putIfAbsent(def.getId(), def);
            }
            return new ArrayList<>(byId.values());
        } catch (Exception e) {
            return defaultStyles();
        }
    }

    public static String serializeStyles(List<ScriptStyleDto> styles) {
        if (styles == null || styles.isEmpty()) {
            return defaultStylesJson();
        }
        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(styles);
        } catch (Exception e) {
            throw new IllegalArgumentException("Không thể lưu cấu hình danh sách phong cách kể: " + e.getMessage());
        }
    }

    public static ResolvedStyle resolveStyle(List<ScriptStyleDto> configuredStyles, String requestedStyleId, String customStylePrompt) {
        String styleId = requestedStyleId != null ? requestedStyleId.trim() : "default";
        if ("custom".equalsIgnoreCase(styleId)) {
            if (customStylePrompt == null || customStylePrompt.trim().isEmpty()) {
                throw new IllegalArgumentException("Hãy nhập prompt phong cách kể tùy chỉnh.");
            }
            String directive = """
                    PHONG CÁCH KỂ TÙY CHỈNH DO NGƯỜI DÙNG CHỈ ĐỊNH:
                    %s
                    """.formatted(customStylePrompt.trim());
            return new ResolvedStyle("custom", "Tùy chỉnh", directive);
        }

        List<ScriptStyleDto> catalog = (configuredStyles != null && !configuredStyles.isEmpty())
                ? configuredStyles
                : defaultStyles();

        ScriptStyleDto matched = catalog.stream()
                .filter(s -> styleId.equalsIgnoreCase(s.getId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Phong cách kể không hợp lệ: " + styleId));

        String directive = matched.getSystemPrompt() != null && !matched.getSystemPrompt().isBlank()
                ? matched.getSystemPrompt()
                : "PHONG CÁCH KỂ: " + matched.getLabel();

        return new ResolvedStyle(matched.getId(), matched.getLabel(), directive);
    }

    public static String buildFullSystemPrompt(String baseSystemPrompt, String styleDirective, String language) {
        String base = (baseSystemPrompt != null && !baseSystemPrompt.isBlank())
                ? baseSystemPrompt.trim()
                : DEFAULT_BASE_SYSTEM_PROMPT.trim();
        String langInstruction = "en".equalsIgnoreCase(language)
                ? "NGÔN NGỮ ĐẦU RA: Viết toàn bộ title và script bằng tiếng Anh (English) tự nhiên, truyền cảm."
                : "NGÔN NGỮ ĐẦU RA: Viết toàn bộ title và script bằng tiếng Việt tự nhiên, giàu nhạc tính khẩu ngữ.";
        return base + "\n\n" + styleDirective.trim() + "\n\n" + langInstruction;
    }

    public record ResolvedStyle(String id, String label, String directive) {
    }
}
