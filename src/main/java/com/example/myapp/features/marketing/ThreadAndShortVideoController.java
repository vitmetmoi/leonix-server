package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.marketing.dto.ThreadActionRequests;
import com.example.myapp.features.marketing.dto.ThreadPostDto;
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
@RequestMapping("/studio")
@RequiredArgsConstructor
public class ThreadAndShortVideoController {

    private final AuthService authService;
    private final ThreadImportService threadImportService;
    private final WorkspaceRunService workspaceRunService;

    @GetMapping("/thread/queue")
    public ResponseEntity<ApiResponse<List<WorkspaceRunDto>>> getThreadQueue(
            @RequestParam(defaultValue = "20") int limit
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(workspaceRunService.listQueue(user, limit)));
    }

    @PostMapping("/thread/import")
    public ResponseEntity<ApiResponse<ThreadPostDto>> importThread(
            @Valid @RequestBody ThreadActionRequests.ImportRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.success(threadImportService.importPublicThread(request.getUrl())));
    }

    @PostMapping("/thread/normalize-speech")
    public ResponseEntity<ApiResponse<Map<String, List<String>>>> normalizeSpeech(
            @RequestBody ThreadActionRequests.TextsRequest request
    ) {
        List<String> normalized = threadImportService.normalizeSpeechTexts(request.getTexts());
        return ResponseEntity.ok(ApiResponse.success(Map.of("texts", normalized)));
    }

    @PostMapping("/thread/caption")
    public ResponseEntity<ApiResponse<WorkspaceRunDto>> createCaptionRun(
            @RequestBody ThreadActionRequests.TextsRequest request
    ) {
        User user = authService.getCurrentUser();
        WorkspaceRunDto run = threadImportService.startCaptionRun(user, request.getTexts());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(ApiResponse.success(run));
    }

    @PostMapping("/short-video/render")
    public ResponseEntity<ApiResponse<Map<String, String>>> renderShortVideoServer(
            @RequestBody ThreadActionRequests.RenderShortVideoRequest request
    ) {
        authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(threadImportService.renderShortVideoServer(request)));
    }
}
