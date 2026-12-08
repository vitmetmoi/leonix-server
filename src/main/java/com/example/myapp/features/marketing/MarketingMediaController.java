package com.example.myapp.features.marketing;

import com.example.myapp.features.marketing.dto.PexelsSearchResponseDto;
import com.example.myapp.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/studio/media")
@RequiredArgsConstructor
public class MarketingMediaController {

    private final MarketingMediaService mediaService;

    @GetMapping("/pexels")
    public ResponseEntity<ApiResponse<PexelsSearchResponseDto>> searchPexels(
            @RequestParam(defaultValue = "nature") String q,
            @RequestParam(defaultValue = "1") int page
    ) {
        return ResponseEntity.ok(ApiResponse.success(mediaService.searchPexelsVideos(q, page)));
    }

    @GetMapping("/proxy")
    public ResponseEntity<byte[]> proxyMedia(@RequestParam String url) {
        return mediaService.proxyAllowedMedia(url);
    }
}
