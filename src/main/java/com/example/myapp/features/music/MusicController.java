package com.example.myapp.features.music;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.music.dto.MusicCatalogPageResponse;
import com.example.myapp.features.music.dto.MusicCategoriesSplitResponse;
import com.example.myapp.features.music.dto.MusicTrackDto;
import com.example.myapp.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/music")
@RequiredArgsConstructor
public class MusicController {

    private final MusicService musicService;
    private final AuthService authService;

    @GetMapping("/categories")
    public ResponseEntity<ApiResponse<MusicCategoriesSplitResponse>> getCategories() {
        return ResponseEntity.ok(ApiResponse.success(musicService.getPublicCategories()));
    }

    @GetMapping("/tracks")
    public ResponseEntity<ApiResponse<MusicCatalogPageResponse>> listTracks(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String mood,
            @RequestParam(required = false) String genre,
            @RequestParam(required = false) String useCase,
            @RequestParam(defaultValue = "popular") String sortBy,
            @RequestParam(defaultValue = "false") boolean savedOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "24") int size
    ) {
        User currentUser = resolveOptionalUser();
        MusicCatalogPageResponse resp = musicService.listTracks(
                currentUser, query, mood, genre, useCase, sortBy, savedOnly, false, false, page, size
        );
        return ResponseEntity.ok(ApiResponse.success(resp));
    }

    @GetMapping("/tracks/{id}")
    public ResponseEntity<ApiResponse<MusicTrackDto>> getTrack(@PathVariable String id) {
        return ResponseEntity.ok(ApiResponse.success(musicService.getTrackById(resolveOptionalUser(), id)));
    }

    @GetMapping("/suggest")
    public ResponseEntity<ApiResponse<MusicTrackDto>> suggestTrack(
            @RequestParam(required = false) String scriptStyle,
            @RequestParam(required = false) String productName
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                musicService.suggestTrack(resolveOptionalUser(), scriptStyle, productName)
        ));
    }

    @PostMapping("/tracks/{id}/favorite")
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> toggleFavorite(@PathVariable String id) {
        User user = authService.getCurrentUser();
        boolean saved = musicService.toggleFavorite(user, id);
        return ResponseEntity.ok(ApiResponse.success(Map.of("saved", saved)));
    }

    private User resolveOptionalUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return null;
        }
        try {
            return authService.getCurrentUser();
        } catch (Exception e) {
            return null;
        }
    }
}
