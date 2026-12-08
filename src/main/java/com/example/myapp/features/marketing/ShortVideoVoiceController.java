package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.marketing.dto.*;
import com.example.myapp.shared.dto.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/studio/voice")
@RequiredArgsConstructor
public class ShortVideoVoiceController {

    private final AuthService authService;
    private final ShortVideoVoiceService voiceService;

    @GetMapping("/catalog")
    public ResponseEntity<ApiResponse<VoiceCatalogDto>> getCatalog() {
        return ResponseEntity.ok(ApiResponse.success(voiceService.getCatalog()));
    }

    @GetMapping("/voices")
    public ResponseEntity<ApiResponse<VoiceCatalogDto.VoiceListResponse>> listVoices(
            @RequestParam(defaultValue = "leonix-free") String provider,
            @RequestParam(defaultValue = "0") int all,
            @RequestParam(required = false) Integer page,
            @RequestParam(name = "page_size", required = false) Integer pageSize,
            @RequestParam(required = false) String search
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                voiceService.listVoices(provider, all == 1, page, pageSize, search)
        ));
    }

    @GetMapping("/languages")
    public ResponseEntity<ApiResponse<List<VoiceCatalogDto.LanguageDto>>> listLanguages(
            @RequestParam(defaultValue = "leonix-free") String provider
    ) {
        return ResponseEntity.ok(ApiResponse.success(voiceService.fetchLanguages(provider)));
    }

    @PostMapping("/quote")
    public ResponseEntity<ApiResponse<VoiceQuoteResponse>> quote(@RequestBody VoiceQuoteRequest request) {
        return ResponseEntity.ok(ApiResponse.success(voiceService.calculateQuote(request)));
    }

    @PostMapping("/synthesize")
    public ResponseEntity<ApiResponse<VoiceSynthesizeResponse>> synthesize(
            @Valid @RequestBody VoiceSynthesizeRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(voiceService.synthesize(user, request)));
    }
}
