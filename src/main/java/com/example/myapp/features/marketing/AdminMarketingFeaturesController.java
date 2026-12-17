package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.marketing.dto.AdminMarketingFeaturesDtos.*;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.shared.dto.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/admin/marketing")
@RequiredArgsConstructor
public class AdminMarketingFeaturesController {

    private final AuthService authService;
    private final AdminMarketingFeaturesService service;

    // ==================== BANNER (/studio/banner) ====================

    @GetMapping("/banner/config")
    public ResponseEntity<ApiResponse<AdminBannerConfigResponse>> getBannerConfig() {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return forbidden();
        }
        return ResponseEntity.ok(ApiResponse.success(service.getBannerConfig()));
    }

    @PutMapping("/banner/config")
    public ResponseEntity<ApiResponse<AdminBannerConfigResponse>> updateBannerConfig(
            @Valid @RequestBody AdminBannerConfigRequest request
    ) {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return forbidden();
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Đã lưu cấu hình AI Banner Quảng Cáo",
                service.updateBannerConfig(request)
        ));
    }

    @PostMapping("/banner/config/test")
    public ResponseEntity<ApiResponse<AdminBannerTestResponse>> testBannerConfig(
            @RequestBody(required = false) AdminBannerTestRequest request
    ) {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return forbidden();
        }
        try {
            AdminBannerTestResponse res = service.testBannerConfig(request);
            return ResponseEntity.ok(ApiResponse.success("Kiểm thử AI Model Banner thành công", res));
        } catch (RuntimeException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.error(ex.getMessage()));
        }
    }

    @GetMapping("/banner/runs")
    public ResponseEntity<ApiResponse<AdminMarketingRunsPage>> listBannerRuns(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size
    ) {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return forbidden();
        }
        return ResponseEntity.ok(ApiResponse.success(
                service.listRunsForKinds(List.of("banner"), query, status, page, size)
        ));
    }

    @PostMapping("/banner/runs/{runUuid}/cancel")
    public ResponseEntity<ApiResponse<WorkspaceRunDto>> cancelBannerRun(@PathVariable String runUuid) {
        return cancelRunInternal(runUuid);
    }

    // ==================== THREADS VIDEO (/studio/thread) ====================

    @GetMapping("/thread/config")
    public ResponseEntity<ApiResponse<AdminThreadConfigResponse>> getThreadConfig() {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return forbidden();
        }
        return ResponseEntity.ok(ApiResponse.success(service.getThreadConfig()));
    }

    @PutMapping("/thread/config")
    public ResponseEntity<ApiResponse<AdminThreadConfigResponse>> updateThreadConfig(
            @Valid @RequestBody AdminThreadConfigRequest request
    ) {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return forbidden();
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Đã lưu cấu hình Threads Video",
                service.updateThreadConfig(request)
        ));
    }

    @PostMapping("/thread/config/test")
    public ResponseEntity<ApiResponse<AdminThreadTestResponse>> testThreadConfig(
            @RequestBody(required = false) AdminThreadTestRequest request
    ) {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return forbidden();
        }
        try {
            AdminThreadTestResponse res = service.testThreadConfig(request);
            return ResponseEntity.ok(ApiResponse.success("Kiểm thử AI Model Threads Video thành công", res));
        } catch (RuntimeException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.error(ex.getMessage()));
        }
    }

    @PostMapping("/thread/test-import")
    public ResponseEntity<ApiResponse<AdminThreadScrapeTestResponse>> testThreadImport(
            @RequestBody Map<String, String> body
    ) {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return forbidden();
        }
        try {
            String url = body != null ? body.get("url") : "";
            return ResponseEntity.ok(ApiResponse.success(service.testThreadScrape(url)));
        } catch (RuntimeException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.error(ex.getMessage()));
        }
    }

    @GetMapping("/thread/runs")
    public ResponseEntity<ApiResponse<AdminMarketingRunsPage>> listThreadRuns(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size
    ) {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return forbidden();
        }
        return ResponseEntity.ok(ApiResponse.success(
                service.listRunsForKinds(List.of("thread_caption"), query, status, page, size)
        ));
    }

    @PostMapping("/thread/runs/{runUuid}/cancel")
    public ResponseEntity<ApiResponse<WorkspaceRunDto>> cancelThreadRun(@PathVariable String runUuid) {
        return cancelRunInternal(runUuid);
    }

    // ==================== FACELESS VIDEO (/studio/faceless) ====================

    @GetMapping("/faceless/config")
    public ResponseEntity<ApiResponse<AdminFacelessConfigResponse>> getFacelessConfig() {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return forbidden();
        }
        return ResponseEntity.ok(ApiResponse.success(service.getFacelessConfig()));
    }

    @PutMapping("/faceless/config")
    public ResponseEntity<ApiResponse<AdminFacelessConfigResponse>> updateFacelessConfig(
            @Valid @RequestBody AdminFacelessConfigRequest request
    ) {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return forbidden();
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Đã lưu cấu hình Faceless Video",
                service.updateFacelessConfig(request)
        ));
    }

    @PostMapping("/faceless/config/test")
    public ResponseEntity<ApiResponse<AdminFacelessTestResponse>> testFacelessConfig(
            @RequestBody(required = false) AdminFacelessTestRequest request
    ) {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return forbidden();
        }
        try {
            AdminFacelessTestResponse res = service.testFacelessConfig(request);
            return ResponseEntity.ok(ApiResponse.success("Kiểm thử AI Model Faceless thành công", res));
        } catch (RuntimeException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.error(ex.getMessage()));
        }
    }

    @GetMapping("/faceless/runs")
    public ResponseEntity<ApiResponse<AdminMarketingRunsPage>> listFacelessRuns(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size
    ) {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return forbidden();
        }
        return ResponseEntity.ok(ApiResponse.success(
                service.listRunsForKinds(List.of("faceless_script"), query, status, page, size)
        ));
    }

    @PostMapping("/faceless/runs/{runUuid}/cancel")
    public ResponseEntity<ApiResponse<WorkspaceRunDto>> cancelFacelessRun(@PathVariable String runUuid) {
        return cancelRunInternal(runUuid);
    }

    // ==================== SHARED PEXELS TEST ====================

    @PostMapping("/pexels/test")
    public ResponseEntity<ApiResponse<AdminPexelsTestResponse>> testPexels(
            @RequestBody(required = false) Map<String, String> body
    ) {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return forbidden();
        }
        String key = body != null ? body.get("apiKey") : null;
        return ResponseEntity.ok(ApiResponse.success(service.testPexels(key)));
    }

    private ResponseEntity<ApiResponse<WorkspaceRunDto>> cancelRunInternal(String runUuid) {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return forbidden();
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Đã hủy tác vụ và hoàn tiền tự động",
                service.cancelRun(runUuid)
        ));
    }

    private static <T> ResponseEntity<ApiResponse<T>> forbidden() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
    }
}
