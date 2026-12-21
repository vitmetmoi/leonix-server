package com.example.myapp.features.developer;

import java.util.*;

/**
 * Generates an OpenAPI 3.0.3 specification document describing LeoNix Developer API v1.
 */
final class OpenApiV1SpecBuilder {

    private OpenApiV1SpecBuilder() {
    }

    static Map<String, Object> build(String serverBaseUrl) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("openapi", "3.0.3");

        Map<String, Object> info = new LinkedHashMap<>();
        info.put("title", "LeoNix Studio Developer API");
        info.put("version", "1.0.0");
        info.put("description", "REST API v1 chính thức cho LeoNix Studio (Ảnh, Video, Giọng nói AI, Tải tệp, Thư viện & Dự án). Xác thực qua Bearer API Key (leonix_sk_...).");
        root.put("info", info);

        root.put("servers", List.of(
                Map.of("url", serverBaseUrl, "description", "LeoNix API Base URL")
        ));

        Map<String, Object> securitySchemes = new LinkedHashMap<>();
        Map<String, Object> bearer = new LinkedHashMap<>();
        bearer.put("type", "http");
        bearer.put("scheme", "bearer");
        bearer.put("bearerFormat", "leonix_sk_... hoặc JWT");
        bearer.put("description", "Tạo key tại /studio/profile#api-keys (tối đa 5 key hoạt động). Gửi kèm header Authorization: Bearer <key>.");
        securitySchemes.put("BearerAuth", bearer);
        root.put("components", Map.of("securitySchemes", securitySchemes));

        Map<String, Object> paths = new LinkedHashMap<>();
        addPath(paths, "/v1/wallet", "get", "Tài khoản", "Lấy số dư credit & hạn mức khả dụng", true,
                List.of(), null, Map.of("200", "Thông tin ví credit", "401", "Thiếu hoặc sai API key"));
        addPath(paths, "/v1/models", "get", "Tài khoản", "Danh sách model AI đang hoạt động", false,
                List.of(queryParam("serviceType", false, "VIDEO | IMAGE | VOICE")), null, Map.of("200", "Danh sách model AI"));
        addPath(paths, "/v1/models/{id}", "get", "Tài khoản", "Chi tiết model AI & capability", false,
                List.of(pathParam("id", "Mã model (ví dụ: bfl/flux-1-schnell)")), null, Map.of("200", "Chi tiết model"));
        addPath(paths, "/v1/pricing", "get", "Tài khoản", "Bảng giá credit theo model", false,
                List.of(queryParam("modelId", false, "Lọc theo modelId cụ thể")), null, Map.of("200", "Bảng giá"));

        addPath(paths, "/v1/images", "post", "Ảnh", "Tạo ảnh AI", true,
                List.of(), jsonBody("prompt", "model", "mode", "aspectRatio", "resolution", "referenceImages"),
                Map.of("201", "Tạo tác vụ / kết quả ảnh thành công", "400", "Tham số sai", "401", "Unauthorized", "402", "Không đủ credit"));

        addPath(paths, "/v1/media/upload", "post", "Tệp", "Tải ảnh, video hoặc audio tham chiếu", true,
                List.of(), null,
                Map.of("201", "Trả về fileUrl để làm tham chiếu", "400", "Định dạng không hỗ trợ", "401", "Unauthorized"));

        addPath(paths, "/v1/jobs", "post", "Video", "Tạo job video / chuyển động AI", true,
                List.of(), jsonBody("model", "mode", "prompt", "duration", "resolution", "aspectRatio", "referenceImages", "drivingVideoUrl", "projectId"),
                Map.of("201", "Đã nhận job tạo video", "400", "Thiếu tham số", "401", "Unauthorized", "402", "Không đủ credit"));
        addPath(paths, "/v1/jobs", "get", "Video", "Danh sách job của tài khoản", true,
                List.of(queryParam("serviceType", false, "VIDEO | IMAGE | VOICE"), queryParam("status", false, "QUEUED | PROCESSING | COMPLETED | FAILED"), queryParam("limit", false, "Số lượng tối đa (1-200)")),
                null, Map.of("200", "Danh sách job mới nhất", "401", "Unauthorized"));
        addPath(paths, "/v1/jobs/{uuid}", "get", "Video", "Kiểm tra trạng thái & kết quả job", true,
                List.of(pathParam("uuid", "jobUuid từ POST /v1/jobs")), null,
                Map.of("200", "Trạng thái và outputUrl", "401", "Unauthorized", "404", "Không tìm thấy job"));
        addPath(paths, "/v1/jobs/{uuid}", "delete", "Video", "Xóa job & hoàn credit nếu đang chờ/chạy", true,
                List.of(pathParam("uuid", "jobUuid cần xóa")), null,
                Map.of("200", "Đã xóa job", "401", "Unauthorized", "404", "Không tìm thấy job"));

        addPath(paths, "/v1/voice/models", "get", "Giọng nói", "Danh sách model giọng nói theo provider", true,
                List.of(queryParam("provider", false, "elevenlabs | minimax | leonix-free")), null,
                Map.of("200", "Danh sách model giọng nói", "401", "Unauthorized"));
        addPath(paths, "/v1/voice/voices", "get", "Giọng nói", "Danh sách giọng đọc (voiceId)", true,
                List.of(queryParam("provider", false, "elevenlabs | minimax | leonix-free"), queryParam("all", false, "0 | 1"), queryParam("page", false, "Số trang"), queryParam("page_size", false, "1-100"), queryParam("search", false, "Từ khóa tìm giọng")),
                null, Map.of("200", "Danh sách giọng đọc", "401", "Unauthorized"));
        addPath(paths, "/v1/voice/languages", "get", "Giọng nói", "Danh sách mã ngôn ngữ hỗ trợ", true,
                List.of(queryParam("provider", false, "elevenlabs | minimax | leonix-free")), null,
                Map.of("200", "Danh sách ngôn ngữ", "401", "Unauthorized"));
        addPath(paths, "/v1/voice/quote", "post", "Giọng nói", "Báo giá chi phí tạo giọng nói (miễn phí)", true,
                List.of(), jsonBody("provider", "modelId", "text", "exportTranscript"),
                Map.of("200", "Tổng ký tự & số credit dự kiến", "401", "Unauthorized"));
        addPath(paths, "/v1/voice/tts", "post", "Giọng nói", "Tạo giọng nói TTS", true,
                List.of(), jsonBody("provider", "modelId", "text", "voiceId", "languageCode", "speed", "pitch", "exportTranscript"),
                Map.of("202", "Job TTS đã tiếp nhận", "400", "Tham số sai", "401", "Unauthorized", "402", "Không đủ credit"));
        addPath(paths, "/v1/voice/tts/{jobUuid}", "get", "Giọng nói", "Lấy kết quả job TTS & phụ đề SRT", true,
                List.of(pathParam("jobUuid", "jobUuid trả về từ /v1/voice/tts")), null,
                Map.of("200", "Trạng thái, outputUrl và transcriptSrt", "401", "Unauthorized", "404", "Không tìm thấy job"));

        addPath(paths, "/v1/library", "get", "Thư viện & Dự án", "Danh sách tài sản media của tài khoản", true,
                List.of(queryParam("type", false, "VIDEO | IMAGE | AUDIO"), queryParam("projectId", false, "Lọc theo dự án"), queryParam("favorite", false, "true | false"), queryParam("page", false, "Trang"), queryParam("size", false, "Kích thước trang")),
                null, Map.of("200", "Danh sách tài sản đã tạo / tải lên", "401", "Unauthorized"));
        addPath(paths, "/v1/projects", "get", "Thư viện & Dự án", "Danh sách dự án sáng tạo", true,
                List.of(), null, Map.of("200", "Danh sách dự án", "401", "Unauthorized"));
        addPath(paths, "/v1/projects", "post", "Thư viện & Dự án", "Tạo dự án mới", true,
                List.of(), jsonBody("name", "kind", "description"),
                Map.of("201", "Dự án vừa tạo", "400", "Tên dự án trống", "401", "Unauthorized"));

        root.put("paths", paths);
        return root;
    }

    @SuppressWarnings("unchecked")
    private static void addPath(
            Map<String, Object> paths,
            String path,
            String method,
            String tag,
            String summary,
            boolean secured,
            List<Map<String, Object>> parameters,
            Map<String, Object> requestBody,
            Map<String, String> responses
    ) {
        Map<String, Object> pathItem = (Map<String, Object>) paths.computeIfAbsent(path, k -> new LinkedHashMap<>());
        Map<String, Object> op = new LinkedHashMap<>();
        op.put("tags", List.of(tag));
        op.put("summary", summary);
        if (secured) {
            op.put("security", List.of(Map.of("BearerAuth", List.of())));
        }
        if (parameters != null && !parameters.isEmpty()) {
            op.put("parameters", parameters);
        }
        if (requestBody != null) {
            op.put("requestBody", requestBody);
        }
        Map<String, Object> respMap = new LinkedHashMap<>();
        responses.forEach((code, desc) -> respMap.put(code, Map.of("description", desc)));
        op.put("responses", respMap);
        pathItem.put(method, op);
    }

    private static Map<String, Object> queryParam(String name, boolean required, String desc) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("in", "query");
        m.put("required", required);
        m.put("description", desc);
        m.put("schema", Map.of("type", "string"));
        return m;
    }

    private static Map<String, Object> pathParam(String name, String desc) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("in", "path");
        m.put("required", true);
        m.put("description", desc);
        m.put("schema", Map.of("type", "string"));
        return m;
    }

    private static Map<String, Object> jsonBody(String... props) {
        Map<String, Object> propsMap = new LinkedHashMap<>();
        for (String p : props) {
            propsMap.put(p, Map.of("type", "string"));
        }
        return Map.of(
                "required", true,
                "content", Map.of(
                        "application/json",
                        Map.of("schema", Map.of("type", "object", "properties", propsMap))
                )
        );
    }
}
