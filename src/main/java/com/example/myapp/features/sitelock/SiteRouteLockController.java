package com.example.myapp.features.sitelock;

import com.example.myapp.features.sitelock.SiteRouteLockDtos.Response;
import com.example.myapp.features.sitelock.SiteRouteLockDtos.UpdateRequest;
import com.example.myapp.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class SiteRouteLockController {
    private final SiteRouteLockService service;

    @GetMapping("/site-locks")
    public ResponseEntity<ApiResponse<List<Response>>> publicLocks() {
        return ResponseEntity.ok(ApiResponse.success(service.list()));
    }

    @GetMapping("/admin/site-locks")
    public ResponseEntity<ApiResponse<List<Response>>> adminLocks() {
        return ResponseEntity.ok(ApiResponse.success(service.list()));
    }

    @PutMapping("/admin/site-locks")
    public ResponseEntity<ApiResponse<Response>> update(@RequestBody UpdateRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Đã cập nhật khóa trang", service.update(request.getRouteKey(), request)));
    }
}
