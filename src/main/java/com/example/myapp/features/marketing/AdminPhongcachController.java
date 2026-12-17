package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.marketing.dto.AdminPhongcachDtos.*;
import com.example.myapp.features.marketing.dto.PhongcachActionDtos.*;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.shared.dto.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/admin/phongcach")
@RequiredArgsConstructor
public class AdminPhongcachController {

    private final AuthService authService;
    private final AdminPhongcachService adminPhongcachService;

    private void requireAdmin() {
        User user = authService.getCurrentUser();
        String role = user != null && user.getRole() != null ? user.getRole().toUpperCase() : "";
        if (!"ADMIN".equals(role)
                && !"ROLE_ADMIN".equals(role)
                && !"SUPER_ADMIN".equals(role)
                && !"ROLE_SUPER_ADMIN".equals(role)) {
            throw new IllegalStateException("FORBIDDEN_ADMIN");
        }
    }

    @GetMapping("/config")
    public ResponseEntity<ApiResponse<AdminPhongcachConfigResponse>> getConfig() {
        try {
            requireAdmin();
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        return ResponseEntity.ok(ApiResponse.success(adminPhongcachService.getConfig()));
    }

    @PutMapping("/config")
    public ResponseEntity<ApiResponse<AdminPhongcachConfigResponse>> updateConfig(
            @Valid @RequestBody AdminPhongcachConfigRequest request
    ) {
        try {
            requireAdmin();
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Đã lưu cấu hình AI Video Phong Cách",
                adminPhongcachService.updateConfig(request)
        ));
    }

    @PostMapping("/config/test")
    public ResponseEntity<ApiResponse<AdminPhongcachTestResponse>> testConfig(
            @RequestBody(required = false) AdminPhongcachTestRequest request
    ) {
        try {
            requireAdmin();
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        try {
            AdminPhongcachTestResponse res = adminPhongcachService.testConfig(request);
            return ResponseEntity.ok(ApiResponse.success(
                    Boolean.TRUE.equals(res.getValid())
                            ? "Kiểm thử AI Model dựng cảnh HTML5 thành công"
                            : "AI Model phản hồi nhưng HTML chưa đạt chuẩn sandbox",
                    res
            ));
        } catch (RuntimeException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.error(ex.getMessage()));
        }
    }

    @GetMapping("/runs")
    public ResponseEntity<ApiResponse<AdminPhongcachRunsPage>> listRuns(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size
    ) {
        try {
            requireAdmin();
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        return ResponseEntity.ok(ApiResponse.success(adminPhongcachService.listRuns(query, status, page, size)));
    }

    @PostMapping("/runs/{runUuid}/cancel")
    public ResponseEntity<ApiResponse<WorkspaceRunDto>> cancelRun(@PathVariable String runUuid) {
        try {
            requireAdmin();
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Đã hủy tác vụ và hoàn tiền tự động",
                adminPhongcachService.cancelRun(runUuid)
        ));
    }

    @GetMapping("/styles")
    public ResponseEntity<ApiResponse<List<StyleTemplateDto>>> listStyles(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String category
    ) {
        try {
            requireAdmin();
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        return ResponseEntity.ok(ApiResponse.success(adminPhongcachService.listAllStyles(query, category)));
    }

    @PostMapping("/styles")
    public ResponseEntity<ApiResponse<StyleTemplateDto>> createStyle(
            @Valid @RequestBody SaveStyleTemplateRequest request
    ) {
        try {
            requireAdmin();
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                "Đã tạo phong cách mới với System Prompt riêng",
                adminPhongcachService.createStyle(request)
        ));
    }

    @PutMapping("/styles/{styleCode}")
    public ResponseEntity<ApiResponse<StyleTemplateDto>> updateStyle(
            @PathVariable String styleCode,
            @Valid @RequestBody SaveStyleTemplateRequest request
    ) {
        try {
            requireAdmin();
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Đã cập nhật phong cách #" + styleCode,
                adminPhongcachService.updateStyle(styleCode, request)
        ));
    }

    @DeleteMapping("/styles/{styleCode}")
    public ResponseEntity<ApiResponse<Void>> deleteStyle(@PathVariable String styleCode) {
        try {
            requireAdmin();
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        adminPhongcachService.deleteStyle(styleCode);
        return ResponseEntity.ok(ApiResponse.success("Đã xóa phong cách tùy chỉnh", null));
    }

    @PostMapping("/styles/{styleCode}/reset-prompt")
    public ResponseEntity<ApiResponse<StyleTemplateDto>> resetStylePrompt(@PathVariable String styleCode) {
        try {
            requireAdmin();
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Đã khôi phục System Prompt mặc định",
                adminPhongcachService.resetBuiltinPrompt(styleCode)
        ));
    }
}
