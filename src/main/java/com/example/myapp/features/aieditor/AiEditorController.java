package com.example.myapp.features.aieditor;

import com.example.myapp.features.aieditor.dto.AiEditorDtos.*;
import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/studio/ai-editor")
@RequiredArgsConstructor
public class AiEditorController {

    private final AuthService authService;
    private final AiEditorService aiEditorService;

    @GetMapping("/config")
    public ResponseEntity<ApiResponse<AiEditorConfigDto>> getConfig() {
        return ResponseEntity.ok(ApiResponse.success(aiEditorService.getConfig()));
    }

    @GetMapping("/projects")
    public ResponseEntity<ApiResponse<List<AiEditorProjectDto>>> listProjects() {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(aiEditorService.listProjects(user)));
    }

    @GetMapping("/queue")
    public ResponseEntity<ApiResponse<List<AiEditorProjectDto>>> getQueue(
            @RequestParam(defaultValue = "20") int limit
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(aiEditorService.getQueue(user, limit)));
    }

    @DeleteMapping("/projects/{editorUuid}")
    public ResponseEntity<ApiResponse<Void>> deleteProject(@PathVariable String editorUuid) {
        User user = authService.getCurrentUser();
        aiEditorService.deleteProject(user, editorUuid);
        return ResponseEntity.ok(ApiResponse.success("Đã xóa dự án AI Editor", null));
    }

    @PostMapping("/plan")
    public ResponseEntity<ApiResponse<PlanAiEditorResponse>> planEdl(
            @RequestBody PlanAiEditorRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                "AI đã lên kịch bản cắt dựng",
                aiEditorService.planEdl(user, request)
        ));
    }

    @PostMapping("/render")
    public ResponseEntity<ApiResponse<RenderAiEditorResponse>> renderProject(
            @RequestBody RenderAiEditorRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                "Xuất video AI Editor hoàn tất",
                aiEditorService.renderProject(user, request)
        ));
    }
}
