package com.example.myapp.features.flow;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.flow.dto.FlowDtos.*;
import com.example.myapp.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/studio/flow")
@RequiredArgsConstructor
public class FlowController {

    private final AuthService authService;
    private final FlowService flowService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<FlowStoryboardDto>>> list(
            @RequestParam(required = false) Long projectId
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(flowService.listStoryboards(user, projectId)));
    }

    @GetMapping("/queue")
    public ResponseEntity<ApiResponse<List<FlowStoryboardDto>>> getQueue(
            @RequestParam(required = false) Long projectId,
            @RequestParam(defaultValue = "20") int limit
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(flowService.getQueue(user, projectId, limit)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<FlowStoryboardDto>> create(
            @RequestBody(required = false) CreateFlowRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success("Đã tạo Bàn Flow mới", flowService.createStoryboard(user, request)));
    }

    @PutMapping("/{flowId}")
    public ResponseEntity<ApiResponse<FlowStoryboardDto>> save(
            @PathVariable Long flowId,
            @RequestBody SaveFlowRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(flowService.saveStoryboard(user, flowId, request)));
    }

    @DeleteMapping("/{flowId}")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Long flowId) {
        User user = authService.getCurrentUser();
        flowService.deleteStoryboard(user, flowId);
        return ResponseEntity.ok(ApiResponse.success("Đã xóa Bàn Flow", null));
    }

    @PostMapping("/{flowId}/shots/{shotId}/render")
    public ResponseEntity<ApiResponse<FlowShotDto>> renderShot(
            @PathVariable Long flowId,
            @PathVariable Long shotId
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                "Đã khởi tạo render shot",
                flowService.renderShot(user, flowId, shotId)
        ));
    }

    @PostMapping("/{flowId}/merge")
    public ResponseEntity<ApiResponse<MergeFlowResponse>> merge(
            @PathVariable Long flowId,
            @RequestBody(required = false) MergeFlowRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                "Ghép MP4 hoàn tất",
                flowService.mergeShots(user, flowId, request)
        ));
    }
}
