package com.example.myapp.features.voice;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.voice.dto.*;
import com.example.myapp.shared.dto.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/studio/voice")
@RequiredArgsConstructor
public class VoiceController {

    private final AuthService authService;
    private final VoiceService voiceService;
    private final AiJobService aiJobService;

    @GetMapping("/queue")
    public ResponseEntity<ApiResponse<List<AiJobResponse>>> getQueue(
            @RequestParam(defaultValue = "20") int limit
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(aiJobService.getQueue(user, "VOICE", limit)));
    }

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
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) String age,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String sort
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                voiceService.listVoices(provider, all == 1, page, pageSize, search, language, gender, age, category, sort)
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
        User user = null;
        try {
            user = authService.getCurrentUser();
        } catch (Exception ignored) {
        }
        return ResponseEntity.ok(ApiResponse.success(voiceService.calculateQuote(user, request)));
    }

    @PostMapping("/synthesize")
    public ResponseEntity<ApiResponse<VoiceSynthesizeResponse>> synthesize(
            @Valid @RequestBody VoiceSynthesizeRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(voiceService.synthesize(user, request)));
    }

    @PostMapping("/enhance-emotions")
    public ResponseEntity<ApiResponse<VoiceEnhanceEmotionsResponse>> enhanceEmotions(
            @Valid @RequestBody VoiceEnhanceEmotionsRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(voiceService.enhanceEmotions(user, request)));
    }

    @PostMapping("/dialogue/quote")
    public ResponseEntity<ApiResponse<VoiceQuoteResponse>> quoteDialogue(
            @RequestBody VoiceDialogueRequest request
    ) {
        User user = null;
        try {
            user = authService.getCurrentUser();
        } catch (Exception ignored) {
        }
        return ResponseEntity.ok(ApiResponse.success(voiceService.quoteDialogue(user, request)));
    }

    @PostMapping("/dialogue")
    public ResponseEntity<ApiResponse<VoiceDialogueResponse>> synthesizeDialogue(
            @Valid @RequestBody VoiceDialogueRequest request
    ) {
        User user = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(voiceService.synthesizeDialogue(user, request)));
    }
}
