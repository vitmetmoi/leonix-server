package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.marketing.dto.MarketingConfigDto;
import com.example.myapp.features.marketing.dto.WorkspaceDraftDto;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.shared.dto.ApiResponse;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/studio/marketing")
@RequiredArgsConstructor
public class MarketingWorkspaceController {

    private final AuthService authService;
    private final MarketingConfigService configService;
    private final WorkspaceDraftService draftService;
    private final WorkspaceRunService runService;

    @GetMapping("/config")
    public ResponseEntity<ApiResponse<MarketingConfigDto>> getConfig() {
        return ResponseEntity.ok(ApiResponse.success(configService.getPublicConfig()));
    }

    @GetMapping("/drafts/{workspaceKey}")
    public ResponseEntity<ApiResponse<WorkspaceDraftDto>> getDraft(@PathVariable String workspaceKey) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(draftService.getDraft(user, workspaceKey)));
    }

    @PutMapping("/drafts/{workspaceKey}")
    public ResponseEntity<ApiResponse<WorkspaceDraftDto>> saveDraft(
            @PathVariable String workspaceKey,
            @RequestBody SaveDraftRequest body
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                draftService.saveDraft(user, workspaceKey, body.getDraft(), body.getProjectId())
        ));
    }

    @GetMapping("/queue")
    public ResponseEntity<ApiResponse<List<WorkspaceRunDto>>> getQueue(
            @RequestParam(defaultValue = "20") int limit
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(runService.listQueue(user, limit)));
    }

    @GetMapping("/runs/{runUuid}")
    public ResponseEntity<ApiResponse<WorkspaceRunDto>> getRun(@PathVariable String runUuid) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(runService.getRun(user, runUuid)));
    }

    @PostMapping("/runs/{runUuid}/cancel")
    public ResponseEntity<ApiResponse<WorkspaceRunDto>> cancelRun(@PathVariable String runUuid) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(runService.cancelRunByUser(user, runUuid)));
    }

    @Data
    public static class SaveDraftRequest {
        private Long projectId;
        private Object draft;
    }
}
