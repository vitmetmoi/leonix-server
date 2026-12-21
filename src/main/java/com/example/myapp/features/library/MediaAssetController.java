package com.example.myapp.features.library;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.library.dto.BatchDeleteAssetsRequest;
import com.example.myapp.features.library.dto.BatchProjectAssignRequest;
import com.example.myapp.features.library.dto.MediaAssetResponse;
import com.example.myapp.shared.dto.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/library")
@RequiredArgsConstructor
@Slf4j
public class MediaAssetController {

    private final MediaAssetService mediaAssetService;
    private final AuthService authService;
    private final AiJobService aiJobService;

    @GetMapping("/queue")
    public ResponseEntity<ApiResponse<List<AiJobResponse>>> getQueue(
            @RequestParam(required = false) String serviceType,
            @RequestParam(defaultValue = "20") int limit
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(aiJobService.getQueue(user, serviceType, limit)));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<MediaAssetResponse>>> listAssets(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Boolean favorite,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "60") int size
    ) {
        User user = authService.getCurrentUser();
        List<MediaAssetResponse> assets = mediaAssetService.listAssets(user, type, projectId, favorite, PageRequest.of(page, size));
        return ResponseEntity.ok(ApiResponse.success(assets));
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<MediaAssetResponse>> uploadAsset(
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) Long projectId
    ) {
        User user = authService.getCurrentUser();
        MediaAssetResponse created = mediaAssetService.uploadAsset(user, file, projectId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Tải tệp vào thư viện thành công", created));
    }

    @PostMapping("/{id}/favorite")
    public ResponseEntity<ApiResponse<MediaAssetResponse>> toggleFavorite(@PathVariable Long id) {
        User user = authService.getCurrentUser();
        MediaAssetResponse response = mediaAssetService.toggleFavorite(user, id);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật trạng thái yêu thích thành công", response));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteAsset(@PathVariable Long id) {
        User user = authService.getCurrentUser();
        mediaAssetService.deleteAsset(user, id);
        return ResponseEntity.ok(ApiResponse.success("Xóa tài sản thành công", null));
    }

    @PostMapping("/batch-delete")
    public ResponseEntity<ApiResponse<Void>> batchDeleteAssets(@Valid @RequestBody BatchDeleteAssetsRequest request) {
        User user = authService.getCurrentUser();
        mediaAssetService.batchDeleteAssets(user, request.getAssetIds());
        return ResponseEntity.ok(ApiResponse.success("Xóa hàng loạt tài sản thành công", null));
    }

    @PostMapping("/batch-project")
    public ResponseEntity<ApiResponse<Void>> batchAssignProject(@Valid @RequestBody BatchProjectAssignRequest request) {
        User user = authService.getCurrentUser();
        mediaAssetService.batchAssignProject(user, request.getAssetIds(), request.getProjectId());
        return ResponseEntity.ok(ApiResponse.success("Đã cập nhật dự án cho các tệp đã chọn", null));
    }
}
