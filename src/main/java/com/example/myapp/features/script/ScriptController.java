package com.example.myapp.features.script;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.script.dto.PublicScriptConfigResponse;
import com.example.myapp.features.script.dto.ScriptGenerateRequest;
import com.example.myapp.features.script.dto.ScriptHistoryResponse;
import com.example.myapp.features.script.dto.ScriptUpdateRequest;
import com.example.myapp.shared.dto.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/scripts")
@RequiredArgsConstructor
@Slf4j
public class ScriptController {

    private final ScriptService scriptService;
    private final AuthService authService;

    @GetMapping("/config")
    public ResponseEntity<ApiResponse<PublicScriptConfigResponse>> getPublicConfig() {
        return ResponseEntity.ok(ApiResponse.success(scriptService.getPublicConfig()));
    }

    @PostMapping("/generate")
    public ResponseEntity<ApiResponse<ScriptHistoryResponse>> generateScript(
            @Valid @RequestBody ScriptGenerateRequest request
    ) {
        User user = authService.getCurrentUser();
        ScriptHistoryResponse response = scriptService.generateScript(user, request);
        if ("FAILED".equalsIgnoreCase(response.getStatus())) {
            String message = response.getErrorMessage() != null && !response.getErrorMessage().isBlank()
                    ? response.getErrorMessage()
                    : "Không tạo được kịch bản";
            return ResponseEntity.ok(ApiResponse.<ScriptHistoryResponse>builder()
                    .success(false)
                    .message(message)
                    .data(response)
                    .build());
        }
        return ResponseEntity.ok(ApiResponse.success("Đã tạo kịch bản thành công", response));
    }

    @GetMapping("/history")
    public ResponseEntity<ApiResponse<List<ScriptHistoryResponse>>> listHistory(
            @RequestParam(defaultValue = "20") int limit
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(scriptService.getUserHistory(user, limit)));
    }

    @PatchMapping("/history/{requestUuid}")
    public ResponseEntity<ApiResponse<ScriptHistoryResponse>> updateHistory(
            @PathVariable String requestUuid,
            @Valid @RequestBody ScriptUpdateRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                "Đã lưu chỉnh sửa kịch bản",
                scriptService.updateUserScript(user, requestUuid, request)
        ));
    }

    @DeleteMapping("/history/{requestUuid}")
    public ResponseEntity<ApiResponse<Void>> deleteHistory(@PathVariable String requestUuid) {
        User user = authService.getCurrentUser();
        scriptService.deleteUserHistory(user, requestUuid);
        return ResponseEntity.ok(ApiResponse.success("Đã xóa lịch sử kịch bản", null));
    }
}
