package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.marketing.dto.BannerGenerateImageRequest;
import com.example.myapp.features.marketing.dto.BannerRunRequest;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.shared.dto.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/studio/banner")
@RequiredArgsConstructor
public class BannerAdController {

    private final AuthService authService;
    private final BannerAdService bannerAdService;

    @GetMapping("/queue")
    public ResponseEntity<ApiResponse<List<AiJobResponse>>> getQueue(
            @RequestParam(defaultValue = "20") int limit
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(bannerAdService.getQueue(user, limit)));
    }

    @PostMapping("/runs")
    public ResponseEntity<ApiResponse<WorkspaceRunDto>> createBriefRun(@Valid @RequestBody BannerRunRequest request) {
        User user = authService.getCurrentUser();
        WorkspaceRunDto run = bannerAdService.startBannerBriefRun(user, request);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.success("Đang phân tích và tạo nội dung banner", run));
    }

    @PostMapping("/image")
    public ResponseEntity<ApiResponse<AiJobResponse>> generateImage(
            @Valid @RequestBody BannerGenerateImageRequest request
    ) {
        User user = authService.getCurrentUser();
        AiJobResponse job = bannerAdService.generateBannerImage(user, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Đã khởi tạo tác vụ tạo ảnh banner", job));
    }
}
