package com.example.myapp.features.sales;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.marketing.GatewayModelLookupHelper;
import com.example.myapp.features.sales.dto.AdminSalesDtos.*;
import com.example.myapp.shared.dto.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/sales")
@RequiredArgsConstructor
public class AdminSalesController {

    private final AuthService authService;
    private final AdminSalesService adminSalesService;

    @GetMapping("/config")
    public ResponseEntity<ApiResponse<AdminSalesConfigResponse>> getConfig() {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        return ResponseEntity.ok(ApiResponse.success(adminSalesService.getConfig()));
    }

    @PutMapping("/config")
    public ResponseEntity<ApiResponse<AdminSalesConfigResponse>> updateConfig(
            @Valid @RequestBody AdminSalesConfigRequest request
    ) {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Đã lưu cấu hình Video Bán Hàng AI",
                adminSalesService.updateConfig(request)
        ));
    }

    @PostMapping("/config/test")
    public ResponseEntity<ApiResponse<AdminSalesTestResponse>> testConfig(
            @RequestBody(required = false) AdminSalesTestRequest request
    ) {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        try {
            AdminSalesTestResponse res = adminSalesService.testConfig(request);
            return ResponseEntity.ok(ApiResponse.success(
                    Boolean.TRUE.equals(res.getValidJson())
                            ? "Kiểm thử AI Model Video Bán Hàng thành công"
                            : "AI Model phản hồi nhưng JSON storyboard chưa đầy đủ",
                    res
            ));
        } catch (RuntimeException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.error(ex.getMessage()));
        }
    }

    @GetMapping("/storyboards")
    public ResponseEntity<ApiResponse<AdminSalesStoryboardsPage>> listStoryboards(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String step,
            @RequestParam(required = false) String generatedBy,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                adminSalesService.listStoryboards(query, status, step, generatedBy, page, size)
        ));
    }

    @PostMapping("/storyboards/{uuid}/fail")
    public ResponseEntity<ApiResponse<AdminSalesStoryboardItem>> markStoryboardFailed(
            @PathVariable String uuid,
            @RequestParam(required = false) String reason
    ) {
        try {
            GatewayModelLookupHelper.requireAdmin(authService);
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Đã đánh dấu dừng storyboard",
                adminSalesService.markStoryboardFailed(uuid, reason)
        ));
    }
}
