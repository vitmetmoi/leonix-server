package com.example.myapp.features.workflow;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.workflow.dto.WorkflowDtos.*;
import com.example.myapp.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/studio/workflow")
@RequiredArgsConstructor
public class WorkflowController {

    private final AuthService authService;
    private final WorkflowService workflowService;

    @GetMapping("/config")
    public ResponseEntity<ApiResponse<WorkflowConfigDto>> getConfig() {
        return ResponseEntity.ok(ApiResponse.success(workflowService.getConfig()));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<WorkflowDto>>> listHistory(
            @RequestParam(required = false) Long projectId
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(workflowService.listHistory(user, projectId)));
    }

    @GetMapping("/queue")
    public ResponseEntity<ApiResponse<List<WorkflowDto>>> getQueue(
            @RequestParam(required = false) Long projectId,
            @RequestParam(defaultValue = "20") int limit
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(workflowService.getQueue(user, projectId, limit)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<WorkflowDto>> saveWorkflow(@RequestBody SaveWorkflowRequest request) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success("Đã lưu Workflow", workflowService.saveWorkflow(user, request)));
    }

    @DeleteMapping("/{workflowUuid}")
    public ResponseEntity<ApiResponse<Void>> deleteWorkflow(@PathVariable String workflowUuid) {
        User user = authService.getCurrentUser();
        workflowService.deleteWorkflow(user, workflowUuid);
        return ResponseEntity.ok(ApiResponse.success("Đã xóa Workflow", null));
    }

    @PostMapping("/ai-generate")
    public ResponseEntity<ApiResponse<AiGenerateWorkflowResponse>> aiGenerate(
            @RequestBody AiGenerateWorkflowRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                "AI tạo workflow thành công",
                workflowService.aiGenerate(user, request)
        ));
    }

    @PostMapping("/ai-edit")
    public ResponseEntity<ApiResponse<AiEditWorkflowResponse>> aiEdit(
            @RequestBody AiEditWorkflowRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                "Đã cập nhật workflow bằng AI",
                workflowService.aiEdit(user, request)
        ));
    }

    @PostMapping("/assemble")
    public ResponseEntity<ApiResponse<AssembleWorkflowResponse>> assemble(
            @RequestBody AssembleWorkflowRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                "Dựng phim hoàn tất",
                workflowService.assembleMovie(user, request)
        ));
    }
}
