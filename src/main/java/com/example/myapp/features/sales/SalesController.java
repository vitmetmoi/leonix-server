package com.example.myapp.features.sales;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.sales.dto.*;
import com.example.myapp.shared.dto.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/studio/sales")
@RequiredArgsConstructor
public class SalesController {

    private final SalesService salesService;
    private final AuthService authService;

    @GetMapping("/draft")
    public ResponseEntity<ApiResponse<SalesDraftDto>> getDraft() {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(salesService.getDraft(user)));
    }

    @PutMapping("/draft")
    public ResponseEntity<ApiResponse<SalesDraftDto>> saveDraft(@RequestBody SalesDraftDto draft) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success("Đã lưu nháp", salesService.saveDraft(user, draft)));
    }

    @PostMapping("/analyze-product")
    public ResponseEntity<ApiResponse<SalesAnalyzeProductResponse>> analyzeProduct(
            @Valid @RequestBody SalesAnalyzeProductRequest request
    ) {
        authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(salesService.analyzeProductUrl(request)));
    }

    @PostMapping("/storyboards")
    public ResponseEntity<ApiResponse<SalesStoryboardResponse>> createStoryboard(
            @Valid @RequestBody CreateSalesStoryboardRequest request
    ) {
        User user = authService.getCurrentUser();
        SalesStoryboardResponse response = salesService.createStoryboard(user, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Đã tạo Storyboard Video Bán Hàng", response));
    }

    @PatchMapping("/storyboards/{uuid}/scenes")
    public ResponseEntity<ApiResponse<SalesStoryboardResponse>> updateScenes(
            @PathVariable String uuid,
            @Valid @RequestBody UpdateSalesScenesRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                "Đã lưu chỉnh sửa cảnh",
                salesService.updateScenes(user, uuid, request)
        ));
    }

    @PostMapping("/storyboards/{uuid}/render")
    public ResponseEntity<ApiResponse<SalesStoryboardResponse>> renderStoryboard(
            @PathVariable String uuid,
            @RequestBody(required = false) RenderSalesStoryboardRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                "Đã gửi tác vụ tạo video bán hàng",
                salesService.renderStoryboard(user, uuid, request)
        ));
    }

    @PostMapping("/storyboards/{uuid}/mix-audio")
    public ResponseEntity<ApiResponse<SalesStoryboardResponse>> mixAudio(
            @PathVariable String uuid,
            @RequestBody(required = false) MixSalesAudioRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                "Đã cập nhật nhạc nền cho video",
                salesService.mixAudio(user, uuid, request)
        ));
    }

    @PostMapping("/storyboards/{uuid}/export-final")
    public ResponseEntity<ApiResponse<SalesStoryboardResponse>> exportFinalVideo(
            @PathVariable String uuid,
            @RequestBody(required = false) ExportSalesFinalRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                "Đã xử lý xuất video hoàn chỉnh",
                salesService.exportFinalVideo(user, uuid, request)
        ));
    }

    @GetMapping("/queue")
    public ResponseEntity<ApiResponse<List<SalesStoryboardResponse>>> getQueue(
            @RequestParam(defaultValue = "20") int limit
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(salesService.getQueue(user, limit)));
    }

    @DeleteMapping("/storyboards/{uuid}")
    public ResponseEntity<ApiResponse<Void>> deleteStoryboard(@PathVariable String uuid) {
        User user = authService.getCurrentUser();
        salesService.deleteStoryboard(user, uuid);
        return ResponseEntity.ok(ApiResponse.success("Đã xoá storyboard", null));
    }
}
