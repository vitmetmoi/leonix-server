package com.example.myapp.features.dubbing;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.dubbing.dto.*;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.voice.dto.VoiceQuoteResponse;
import com.example.myapp.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/studio/dub")
@RequiredArgsConstructor
public class DubbingController {

    private final AuthService authService;
    private final DubbingService dubbingService;
    private final AiJobService aiJobService;

    @GetMapping("/queue")
    public ResponseEntity<ApiResponse<List<AiJobResponse>>> getQueue(
            @RequestParam(defaultValue = "20") int limit
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(aiJobService.getQueue(user, "VIDEO", limit)));
    }

    @GetMapping("/config")
    public ResponseEntity<ApiResponse<DubConfigDto>> getConfig() {
        return ResponseEntity.ok(ApiResponse.success(dubbingService.getConfig()));
    }

    @GetMapping("/sources")
    public ResponseEntity<ApiResponse<List<DubSourceItemDto>>> listSources() {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(dubbingService.listUserSources(user)));
    }

    @PostMapping("/transcribe/quote")
    public ResponseEntity<ApiResponse<Map<String, Object>>> quoteTranscribe(
            @RequestBody(required = false) Map<String, Object> body
    ) {
        User user = null;
        try {
            user = authService.getCurrentUser();
        } catch (Exception ignored) {
        }
        double durationSeconds = 10.0;
        if (body != null && body.get("durationSeconds") instanceof Number n) {
            durationSeconds = n.doubleValue();
        }
        return ResponseEntity.ok(ApiResponse.success(dubbingService.quoteTranscribe(user, durationSeconds)));
    }

    @PostMapping("/transcribe")
    public ResponseEntity<ApiResponse<DubTranscribeResponse>> transcribe(
            @RequestBody DubTranscribeRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(dubbingService.transcribe(user, request)));
    }

    @PostMapping("/translate")
    public ResponseEntity<ApiResponse<DubTranslateResponse>> translate(
            @RequestBody DubTranslateRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(dubbingService.translate(user, request)));
    }

    @PostMapping("/quote")
    public ResponseEntity<ApiResponse<VoiceQuoteResponse>> quoteRender(
            @RequestBody DubRenderRequest request
    ) {
        User user = null;
        try {
            user = authService.getCurrentUser();
        } catch (Exception ignored) {
        }
        return ResponseEntity.ok(ApiResponse.success(dubbingService.quoteRender(user, request)));
    }

    @PostMapping("/render")
    public ResponseEntity<ApiResponse<DubRenderResponse>> render(
            @RequestBody DubRenderRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(dubbingService.render(user, request)));
    }
}
