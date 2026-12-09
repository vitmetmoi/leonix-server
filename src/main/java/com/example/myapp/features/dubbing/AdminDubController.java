package com.example.myapp.features.dubbing;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.dubbing.dto.AdminDubConfigDto;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.marketing.MarketingConfigService;
import com.example.myapp.features.marketing.MarketingFeatureConfig;
import com.example.myapp.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

@RestController
@RequestMapping("/admin/dub")
@RequiredArgsConstructor
public class AdminDubController {

    private final AuthService authService;
    private final MarketingConfigService marketingConfigService;
    private final FfmpegMediaService ffmpegMediaService;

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
    public ResponseEntity<ApiResponse<AdminDubConfigDto>> getDubConfig() {
        requireAdmin();
        MarketingFeatureConfig cfg = marketingConfigService.getOrCreateConfig();
        return ResponseEntity.ok(ApiResponse.success(toDto(cfg)));
    }

    @PutMapping("/config")
    public ResponseEntity<ApiResponse<AdminDubConfigDto>> updateDubConfig(@RequestBody AdminDubConfigDto req) {
        requireAdmin();
        MarketingFeatureConfig saved = marketingConfigService.updateSttConfig(
                req.getSttEndpointUrl(),
                req.getSttApiKey(),
                Boolean.TRUE.equals(req.getClearSttApiKey()),
                req.getSttModel(),
                req.getSttCostPerMinute()
        );
        return ResponseEntity.ok(ApiResponse.success("Đã lưu cấu hình Speech-to-Text (STT)", toDto(saved)));
    }

    private AdminDubConfigDto toDto(MarketingFeatureConfig cfg) {
        String key = cfg.getSttApiKeyEncrypted();
        boolean keyPresent = key != null && !key.isBlank();
        String masked = null;
        if (keyPresent) {
            String trimmed = key.trim();
            masked = trimmed.length() <= 8
                    ? "••••••••"
                    : trimmed.substring(0, 4) + "••••" + trimmed.substring(trimmed.length() - 4);
        }
        return AdminDubConfigDto.builder()
                .sttEndpointUrl(cfg.getSttEndpointUrl())
                .sttApiKeyConfigured(keyPresent)
                .sttApiKeyMasked(masked)
                .sttModel(cfg.getSttModel() != null ? cfg.getSttModel() : "whisper-1")
                .sttCostPerMinute(cfg.getSttCostPerMinute() != null ? cfg.getSttCostPerMinute() : BigDecimal.ZERO)
                .sttConfigured(cfg.getSttEndpointUrl() != null && !cfg.getSttEndpointUrl().isBlank())
                .ffmpegAvailable(ffmpegMediaService.isAvailable())
                .build();
    }
}
