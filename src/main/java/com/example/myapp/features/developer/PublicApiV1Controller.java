package com.example.myapp.features.developer;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.gateway.AiGatewayService;
import com.example.myapp.features.gateway.dto.AiModelDto;
import com.example.myapp.features.gateway.dto.AiModelPricingDto;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.generator.dto.CreateImageJobRequest;
import com.example.myapp.features.generator.dto.CreateVideoJobRequest;
import com.example.myapp.features.generator.dto.CreateVoiceJobRequest;
import com.example.myapp.features.library.MediaAssetService;
import com.example.myapp.features.library.dto.MediaAssetResponse;
import com.example.myapp.features.upload.FileUploadService;
import com.example.myapp.features.upload.dto.UploadResponse;
import com.example.myapp.features.voice.VoiceService;
import com.example.myapp.features.voice.dto.VoiceCatalogDto;
import com.example.myapp.features.voice.dto.VoiceQuoteRequest;
import com.example.myapp.features.voice.dto.VoiceQuoteResponse;
import com.example.myapp.features.wallet.WalletService;
import com.example.myapp.features.wallet.dto.WalletResponse;
import com.example.myapp.features.workspace.WorkspaceService;
import com.example.myapp.features.workspace.dto.ProjectCreateRequest;
import com.example.myapp.features.workspace.dto.ProjectResponse;
import com.example.myapp.shared.dto.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

/**
 * Public / Developer REST API v1 exposing authenticated Bearer (leonix_sk_... or JWT) endpoints
 * documented interactively at /docs.
 */
@RestController
@RequestMapping("/v1")
@RequiredArgsConstructor
@Slf4j
public class PublicApiV1Controller {

    private final AuthService authService;
    private final AiGatewayService aiGatewayService;
    private final AiJobService aiJobService;
    private final FileUploadService fileUploadService;
    private final MediaAssetService mediaAssetService;
    private final VoiceService voiceService;
    private final WalletService walletService;
    private final WorkspaceService workspaceService;

    @GetMapping("/openapi.json")
    public ResponseEntity<Map<String, Object>> getOpenApiSpec(HttpServletRequest request) {
        String contextPath = request.getContextPath() != null ? request.getContextPath() : "/api";
        int port = request.getServerPort();
        boolean isDefaultPort = ("http".equalsIgnoreCase(request.getScheme()) && port == 80)
                || ("https".equalsIgnoreCase(request.getScheme()) && port == 443);
        String baseUrl = request.getScheme() + "://" + request.getServerName()
                + (isDefaultPort ? "" : ":" + port) + contextPath;
        return ResponseEntity.ok(OpenApiV1SpecBuilder.build(baseUrl));
    }

    @GetMapping("/models")
    public ResponseEntity<ApiResponse<List<AiModelDto>>> listModels(
            @RequestParam(required = false) String serviceType
    ) {
        return ResponseEntity.ok(ApiResponse.success(aiGatewayService.getCatalog(serviceType)));
    }

    @GetMapping("/models/{*id}")
    public ResponseEntity<ApiResponse<AiModelDto>> getModel(@PathVariable String id) {
        String cleanId = id != null && id.startsWith("/") ? id.substring(1) : id;
        return ResponseEntity.ok(ApiResponse.success(aiGatewayService.getModel(cleanId)));
    }

    @GetMapping("/pricing")
    public ResponseEntity<ApiResponse<List<AiModelPricingDto>>> getPricing(
            @RequestParam(required = false) String modelId
    ) {
        return ResponseEntity.ok(ApiResponse.success(aiGatewayService.getPricing(modelId)));
    }

    @GetMapping("/wallet")
    public ResponseEntity<ApiResponse<WalletResponse>> getWallet() {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(walletService.getWalletResponse(user)));
    }

    @PostMapping("/images")
    public ResponseEntity<ApiResponse<AiJobResponse>> createImage(
            @Valid @RequestBody CreateImageJobRequest request
    ) {
        User user = authService.getCurrentUser();
        AiJobResponse resp = aiJobService.createImageJob(user, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Khởi tạo tác vụ tạo ảnh thành công", resp));
    }

    @PostMapping(value = "/media/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<?>> uploadMedia(
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "false") boolean saveToLibrary,
            @RequestParam(required = false) Long projectId
    ) {
        User user = authService.getCurrentUser();
        if (saveToLibrary) {
            MediaAssetResponse saved = mediaAssetService.uploadAsset(user, file, projectId);
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(ApiResponse.success("Tải tệp và lưu thư viện thành công", saved));
        }
        UploadResponse uploaded = fileUploadService.uploadMedia(file);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Tải tệp tham chiếu thành công", uploaded));
    }

    @PostMapping("/jobs")
    public ResponseEntity<ApiResponse<AiJobResponse>> createJob(
            @Valid @RequestBody CreateVideoJobRequest request
    ) {
        User user = authService.getCurrentUser();
        AiJobResponse resp = aiJobService.createVideoJob(user, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Khởi tạo tác vụ tạo video thành công", resp));
    }

    @GetMapping("/jobs")
    public ResponseEntity<ApiResponse<List<AiJobResponse>>> listJobs(
            @RequestParam(required = false) String serviceType,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "30") int limit
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(aiJobService.listJobs(user, serviceType, status, limit)));
    }

    @GetMapping("/jobs/{uuid}")
    public ResponseEntity<ApiResponse<AiJobResponse>> getJob(@PathVariable String uuid) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(aiJobService.getJob(user, uuid)));
    }

    @DeleteMapping("/jobs/{uuid}")
    public ResponseEntity<ApiResponse<Void>> deleteJob(@PathVariable String uuid) {
        User user = authService.getCurrentUser();
        aiJobService.deleteJob(user, uuid);
        return ResponseEntity.ok(ApiResponse.success("Đã xóa tác vụ thành công", null));
    }

    @GetMapping("/voice/models")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> listVoiceModels(
            @RequestParam(required = false) String provider
    ) {
        authService.getCurrentUser();
        VoiceCatalogDto catalog = voiceService.getCatalog();
        List<VoiceCatalogDto.ProviderDto> providers = catalog != null && catalog.getProviders() != null
                ? catalog.getProviders()
                : List.of();
        String filter = provider != null && !provider.isBlank() ? provider.trim().toLowerCase(Locale.ROOT) : null;
        List<Map<String, Object>> out = new ArrayList<>();
        for (VoiceCatalogDto.ProviderDto prov : providers) {
            if (filter != null && (prov.getId() == null || !prov.getId().toLowerCase(Locale.ROOT).equals(filter))) {
                continue;
            }
            if (prov.getModels() == null) continue;
            for (VoiceCatalogDto.ModelDto m : prov.getModels()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("model_id", m.getId());
                item.put("provider", prov.getId());
                item.put("name", m.getName());
                item.put("description", m.getDescription());
                item.put("credits_per_char", m.getCreditsPerChar());
                item.put("supports_emotions", m.isSupportsEmotions());
                item.put("supports_srt", m.isSupportsSrt());
                item.put("supported_languages", m.getSupportedLanguages());
                out.add(item);
            }
        }
        return ResponseEntity.ok(ApiResponse.success(out));
    }

    @GetMapping("/voice/voices")
    public ResponseEntity<ApiResponse<VoiceCatalogDto.VoiceListResponse>> listVoices(
            @RequestParam(defaultValue = "elevenlabs") String provider,
            @RequestParam(defaultValue = "1") int all,
            @RequestParam(required = false) Integer page,
            @RequestParam(name = "page_size", required = false) Integer pageSize,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String language
    ) {
        authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                voiceService.listVoices(provider, all == 1, page, pageSize, search, language, null, null, null, null)
        ));
    }

    @GetMapping("/voice/languages")
    public ResponseEntity<ApiResponse<List<VoiceCatalogDto.LanguageDto>>> listVoiceLanguages(
            @RequestParam(defaultValue = "elevenlabs") String provider
    ) {
        authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(voiceService.fetchLanguages(provider)));
    }

    @PostMapping("/voice/quote")
    public ResponseEntity<ApiResponse<VoiceQuoteResponse>> quoteVoice(
            @RequestBody Map<String, Object> body
    ) {
        User user = authService.getCurrentUser();
        VoiceQuoteRequest req = toVoiceQuoteRequest(body);
        return ResponseEntity.ok(ApiResponse.success(voiceService.calculateQuote(user, req)));
    }

    @PostMapping("/voice/tts")
    public ResponseEntity<ApiResponse<AiJobResponse>> createVoiceTts(
            @Valid @RequestBody CreateVoiceJobRequest request
    ) {
        User user = authService.getCurrentUser();
        AiJobResponse resp = aiJobService.createVoiceJob(user, request);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.success("Đã tiếp nhận job tạo giọng nói", resp));
    }

    @GetMapping("/voice/tts/{jobUuid}")
    public ResponseEntity<ApiResponse<AiJobResponse>> getVoiceTtsResult(@PathVariable String jobUuid) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(aiJobService.getJob(user, jobUuid)));
    }

    @GetMapping("/library")
    public ResponseEntity<ApiResponse<List<MediaAssetResponse>>> listLibraryAssets(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Boolean favorite,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "60") int size
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                mediaAssetService.listAssets(user, type, projectId, favorite, PageRequest.of(page, size))
        ));
    }

    @GetMapping("/projects")
    public ResponseEntity<ApiResponse<List<ProjectResponse>>> listProjects() {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(workspaceService.listProjects(user)));
    }

    @PostMapping("/projects")
    public ResponseEntity<ApiResponse<ProjectResponse>> createProject(
            @Valid @RequestBody ProjectCreateRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Tạo dự án thành công", workspaceService.createProject(user, request)));
    }

    @SuppressWarnings("unchecked")
    private VoiceQuoteRequest toVoiceQuoteRequest(Map<String, Object> body) {
        if (body == null) return new VoiceQuoteRequest();
        String provider = body.get("provider") != null ? String.valueOf(body.get("provider")) : null;
        String modelId = body.get("modelId") != null ? String.valueOf(body.get("modelId")) : null;
        boolean exportSrt = Boolean.TRUE.equals(body.get("exportSrt")) || Boolean.TRUE.equals(body.get("exportTranscript"));
        List<String> segments = new ArrayList<>();
        if (body.get("segments") instanceof List<?> rawList) {
            for (Object o : rawList) {
                if (o != null) segments.add(String.valueOf(o));
            }
        } else if (body.get("text") != null) {
            segments.add(String.valueOf(body.get("text")));
        }
        return VoiceQuoteRequest.builder()
                .provider(provider)
                .modelId(modelId)
                .exportSrt(exportSrt)
                .segments(segments)
                .build();
    }
}
