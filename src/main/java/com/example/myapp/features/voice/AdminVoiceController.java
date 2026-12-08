package com.example.myapp.features.voice;

import com.example.myapp.features.voice.dto.*;
import com.example.myapp.shared.dto.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/admin/voices")
@RequiredArgsConstructor
public class AdminVoiceController {

    private final AdminVoiceService adminVoiceService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<AdminVoiceDto>>> listVoices(
            @RequestParam String providerId,
            @RequestParam(defaultValue = "true") boolean includeInactive
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                adminVoiceService.listProviderVoices(providerId, includeInactive)
        ));
    }

    @PostMapping("/{providerId}")
    public ResponseEntity<ApiResponse<AdminVoiceDto>> saveVoice(
            @PathVariable String providerId,
            @Valid @RequestBody AdminSaveVoiceRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Đã lưu giọng đọc",
                adminVoiceService.saveVoice(providerId, request)
        ));
    }

    @DeleteMapping("/{providerId}/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteVoice(
            @PathVariable String providerId,
            @PathVariable Long id
    ) {
        adminVoiceService.deleteVoice(providerId, id);
        return ResponseEntity.ok(ApiResponse.success("Đã xóa giọng đọc", null));
    }

    @PostMapping("/{providerId}/bulk")
    public ResponseEntity<ApiResponse<AdminBulkVoicesResponse>> bulkVoices(
            @PathVariable String providerId,
            @Valid @RequestBody AdminBulkVoicesRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Thực hiện thao tác hàng loạt thành công",
                adminVoiceService.bulkVoices(providerId, request)
        ));
    }

    @PostMapping("/{providerId}/sync")
    public ResponseEntity<ApiResponse<AdminSyncVoicesResponse>> syncVoicesFromEndpoint(
            @PathVariable String providerId,
            @RequestBody AdminSyncVoicesRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Đồng bộ giọng đọc từ endpoint thành công",
                adminVoiceService.syncVoicesFromEndpoint(providerId, request)
        ));
    }
}
