package com.example.myapp.features.admin;

import com.example.myapp.features.requestaudit.RequestAuditQueryService;
import com.example.myapp.features.statistics.RequestAuditStatisticsService;
import com.example.myapp.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/request-audit")
@RequiredArgsConstructor
public class RequestAuditAdminController {
    private final RequestAuditQueryService queryService;
    private final RequestAuditStatisticsService statistics;

    @GetMapping("/history")
    public ResponseEntity<ApiResponse<?>> history(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String serviceType,
            @RequestParam(required = false) String modelId
    ) {
        return ResponseEntity.ok(ApiResponse.success(queryService.searchHistory(query, serviceType, modelId, page, size)));
    }

    @GetMapping("/history/{id}")
    public ResponseEntity<ApiResponse<?>> historyDetail(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(queryService.getHistoryDetail(id)));
    }

    @GetMapping("/history/stats")
    public ResponseEntity<ApiResponse<?>> historyStats() {
        return ResponseEntity.ok(ApiResponse.success(statistics.successStats()));
    }

    @GetMapping("/errors")
    public ResponseEntity<ApiResponse<?>> errors(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String serviceType,
            @RequestParam(required = false) String stage
    ) {
        return ResponseEntity.ok(ApiResponse.success(queryService.searchErrors(query, serviceType, stage, page, size)));
    }

    @GetMapping("/errors/{id}")
    public ResponseEntity<ApiResponse<?>> errorDetail(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(queryService.getErrorDetail(id)));
    }

    @GetMapping("/errors/stats")
    public ResponseEntity<ApiResponse<?>> errorStats() {
        return ResponseEntity.ok(ApiResponse.success(statistics.errorStats()));
    }
}
