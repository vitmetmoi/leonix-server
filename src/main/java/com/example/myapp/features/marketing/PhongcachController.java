package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.marketing.dto.CreateStyleSceneRequest;
import com.example.myapp.features.marketing.dto.PhongcachActionDtos.*;
import com.example.myapp.features.marketing.dto.StyleSceneDto;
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
@RequestMapping("/studio/phongcach")
@RequiredArgsConstructor
public class PhongcachController {

    private final AuthService authService;
    private final PhongcachService phongcachService;

    @GetMapping("/scenes")
    public ResponseEntity<ApiResponse<List<StyleSceneDto>>> listScenes() {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(phongcachService.listScenes(user)));
    }

    @GetMapping("/queue")
    public ResponseEntity<ApiResponse<List<StyleSceneDto>>> getQueue(
            @RequestParam(defaultValue = "20") int limit
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(phongcachService.getQueue(user, limit)));
    }

    @GetMapping({"/runs/queue", "/queue/live"})
    public ResponseEntity<ApiResponse<PhongcachQueueStateDto>> getLiveQueue(
            @RequestParam(defaultValue = "20") int limit
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(phongcachService.getLiveQueue(user, limit)));
    }

    @GetMapping("/scenes/{sceneUuid}")
    public ResponseEntity<ApiResponse<StyleSceneDto>> getScene(@PathVariable String sceneUuid) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(phongcachService.getScene(user, sceneUuid)));
    }

    @GetMapping("/styles")
    public ResponseEntity<ApiResponse<List<StyleTemplateDto>>> listStyles() {
        return ResponseEntity.ok(ApiResponse.success(phongcachService.listPublicStyles()));
    }

    @PostMapping("/script-plan")
    public ResponseEntity<ApiResponse<WorkspaceRunDto>> planScript(
            @Valid @RequestBody ScriptPlanRequest request
    ) {
        User user = authService.getCurrentUser();
        WorkspaceRunDto run = phongcachService.planScriptRun(user, request);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(ApiResponse.success(run));
    }

    @PostMapping("/scenes")
    public ResponseEntity<ApiResponse<WorkspaceRunDto>> createSceneRun(
            @Valid @RequestBody CreateStyleSceneRequest request
    ) {
        User user = authService.getCurrentUser();
        WorkspaceRunDto run = phongcachService.createSceneRun(user, request);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(ApiResponse.success(run));
    }

    @PostMapping("/scenes/{sceneUuid}/edit-segments")
    public ResponseEntity<ApiResponse<WorkspaceRunDto>> editSegments(
            @PathVariable String sceneUuid,
            @Valid @RequestBody EditStyleSceneSegmentsRequest request
    ) {
        User user = authService.getCurrentUser();
        WorkspaceRunDto run = phongcachService.editSceneSegmentsRun(user, sceneUuid, request);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(ApiResponse.success(run));
    }

    @PostMapping("/scenes/{sceneUuid}/repair")
    public ResponseEntity<ApiResponse<WorkspaceRunDto>> repairScene(
            @PathVariable String sceneUuid,
            @RequestBody(required = false) Map<String, String> body
    ) {
        User user = authService.getCurrentUser();
        String err = body != null ? body.get("error") : "";
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.success(phongcachService.repairSceneRun(user, sceneUuid, err)));
    }

    @PatchMapping("/scenes/{sceneUuid}/clip")
    public ResponseEntity<ApiResponse<StyleSceneDto>> attachClip(
            @PathVariable String sceneUuid,
            @RequestBody Map<String, String> body
    ) {
        User user = authService.getCurrentUser();
        String clipUrl = body != null ? body.get("exportedClipUrl") : null;
        return ResponseEntity.ok(ApiResponse.success(phongcachService.attachClipUrl(user, sceneUuid, clipUrl)));
    }

    @PatchMapping("/scenes/{sceneUuid}/subtitle")
    public ResponseEntity<ApiResponse<StyleSceneDto>> updateSubtitle(
            @PathVariable String sceneUuid,
            @RequestBody(required = false) UpdateStyleSceneSubtitleRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(phongcachService.updateSceneSubtitle(user, sceneUuid, request)));
    }
}
