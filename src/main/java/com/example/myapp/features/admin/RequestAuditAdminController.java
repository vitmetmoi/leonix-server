package com.example.myapp.features.admin;

import com.example.myapp.features.requestaudit.*;
import com.example.myapp.features.statistics.RequestAuditStatisticsService;
import com.example.myapp.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/request-audit")
@RequiredArgsConstructor
public class RequestAuditAdminController {
    private final AiRequestHistoryRepository historyRepository;
    private final AiRequestErrorRepository errorRepository;
    private final RequestAuditStatisticsService statistics;

    @GetMapping("/history")
    public ResponseEntity<ApiResponse<?>> history(@RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="50") int size) {
        return ResponseEntity.ok(ApiResponse.success(historyRepository.findAll(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "completedAt")))));
    }
    @GetMapping("/history/stats") public ResponseEntity<ApiResponse<?>> historyStats() { return ResponseEntity.ok(ApiResponse.success(statistics.successStats())); }
    @GetMapping("/errors")
    public ResponseEntity<ApiResponse<?>> errors(@RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="50") int size) {
        return ResponseEntity.ok(ApiResponse.success(errorRepository.findAll(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "failedAt")))));
    }
    @GetMapping("/errors/stats") public ResponseEntity<ApiResponse<?>> errorStats() { return ResponseEntity.ok(ApiResponse.success(statistics.errorStats())); }
}
