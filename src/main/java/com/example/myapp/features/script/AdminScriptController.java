package com.example.myapp.features.script;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.script.dto.*;
import com.example.myapp.shared.dto.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/scripts")
@RequiredArgsConstructor
@Slf4j
public class AdminScriptController {

    private final ScriptService scriptService;
    private final AuthService authService;

    private User requireAdmin() {
        User user = authService.getCurrentUser();
        String role = user != null && user.getRole() != null ? user.getRole().toUpperCase() : "";
        if (!"ADMIN".equals(role) && !"ROLE_ADMIN".equals(role)) {
            throw new IllegalStateException("FORBIDDEN_ADMIN");
        }
        return user;
    }

    @GetMapping("/config")
    public ResponseEntity<ApiResponse<AdminScriptConfigResponse>> getAdminConfig() {
        try {
            requireAdmin();
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        return ResponseEntity.ok(ApiResponse.success(scriptService.getAdminConfig()));
    }

    @PutMapping("/config")
    public ResponseEntity<ApiResponse<AdminScriptConfigResponse>> updateAdminConfig(
            @Valid @RequestBody AdminScriptConfigRequest request
    ) {
        try {
            requireAdmin();
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Đã lưu cấu hình AI Script Writer",
                scriptService.updateAdminConfig(request)
        ));
    }

    @PostMapping("/config/test")
    public ResponseEntity<ApiResponse<ScriptHistoryResponse>> testAdminConfig(
            @RequestBody(required = false) ScriptGenerateRequest request
    ) {
        User admin;
        try {
            admin = requireAdmin();
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        ScriptGenerateRequest safeReq = request != null
                ? request
                : ScriptGenerateRequest.builder()
                        .story("Tại sao sự tử tế vô điều kiện lại là liều thuốc độc?")
                        .narrationStyle("mature-truth")
                        .language("vi")
                        .build();
        try {
            return ResponseEntity.ok(ApiResponse.success("Kiểm thử Script AI Model thành công", scriptService.testAdminConfig(admin, safeReq)));
        } catch (RuntimeException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.error(ex.getMessage()));
        }
    }

    @GetMapping("/history")
    public ResponseEntity<ApiResponse<AdminScriptHistoryPageResponse>> getAdminHistory(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String narrationStyle,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size
    ) {
        try {
            requireAdmin();
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Admin role required"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                scriptService.getAdminHistory(query, status, narrationStyle, page, size)
        ));
    }
}
