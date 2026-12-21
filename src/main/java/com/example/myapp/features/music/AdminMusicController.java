package com.example.myapp.features.music;

import com.example.myapp.features.music.dto.*;
import com.example.myapp.shared.dto.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/admin/music")
@RequiredArgsConstructor
public class AdminMusicController {

    private final MusicService musicService;

    @GetMapping("/categories")
    public ResponseEntity<ApiResponse<MusicCategoriesSplitResponse>> listCategories() {
        return ResponseEntity.ok(ApiResponse.success(musicService.getPublicCategories()));
    }

    @GetMapping("/tracks")
    public ResponseEntity<ApiResponse<MusicCatalogPageResponse>> listTracks(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String mood,
            @RequestParam(required = false) String genre,
            @RequestParam(required = false) String useCase,
            @RequestParam(defaultValue = "popular") String sortBy,
            @RequestParam(defaultValue = "true") boolean includeInactive,
            @RequestParam(defaultValue = "true") boolean includePremium,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                musicService.listTracks(
                        null, query, mood, genre, useCase, sortBy, false, includeInactive, includePremium, page, size
                )
        ));
    }

    @PostMapping("/sync-freetouse")
    public ResponseEntity<ApiResponse<MusicSyncResponse>> syncFromFreeToUse(
            @RequestBody(required = false) MusicSyncRequest request
    ) {
        MusicSyncResponse res = musicService.syncFromFreeToUse(request);
        return ResponseEntity.ok(ApiResponse.success("Đồng bộ kho nhạc Free To Use thành công", res));
    }

    @PostMapping("/tracks")
    public ResponseEntity<ApiResponse<MusicTrackDto>> saveTrack(@Valid @RequestBody SaveMusicTrackRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Đã lưu bài nhạc", musicService.adminSaveTrack(request)));
    }

    @PutMapping("/tracks/{id}/toggle-status")
    public ResponseEntity<ApiResponse<Void>> toggleStatus(
            @PathVariable String id,
            @RequestBody Map<String, Boolean> body
    ) {
        boolean isActive = Boolean.TRUE.equals(body.get("isActive"));
        musicService.adminToggleTrackStatus(id, isActive);
        return ResponseEntity.ok(ApiResponse.success("Đã cập nhật trạng thái bài nhạc", null));
    }

    @DeleteMapping("/tracks/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteTrack(@PathVariable String id) {
        musicService.adminDeleteTrack(id);
        return ResponseEntity.ok(ApiResponse.success("Đã xoá bài nhạc", null));
    }
}
