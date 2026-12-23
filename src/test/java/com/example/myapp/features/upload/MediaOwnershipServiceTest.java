package com.example.myapp.features.upload;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.generator.AiJobRepository;
import com.example.myapp.features.library.MediaAssetRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class MediaOwnershipServiceTest {

    @Test
    void allowsOwnedAssetAndRejectsAnotherUsersLocalPath(@TempDir Path tempDir) {
        PublicMediaUrlResolver resolver = new PublicMediaUrlResolver("", "/api", tempDir.toString());
        MediaAssetRepository assets = mock(MediaAssetRepository.class);
        AiJobRepository jobs = mock(AiJobRepository.class);
        when(assets.findUrlsByUserId(7L)).thenReturn(List.of("/uploads/media/owned.mp4"));
        when(jobs.findOutputMediaUrlsByUserId(7L)).thenReturn(List.of());
        MediaOwnershipService service = new MediaOwnershipService(resolver, assets, jobs);
        User user = User.builder().id(7L).build();

        assertDoesNotThrow(() -> service.requireReadable(user, "/api/uploads/media/owned.mp4"));
        assertThrows(IllegalArgumentException.class,
                () -> service.requireReadable(user, "/uploads/media/other-user.mp4"));
    }

    @Test
    void allowsPublicMusicCatalogButDoesNotAllowUnknownLocalCache(@TempDir Path tempDir) {
        PublicMediaUrlResolver resolver = new PublicMediaUrlResolver("", "/api", tempDir.toString());
        MediaOwnershipService service = new MediaOwnershipService(
                resolver, mock(MediaAssetRepository.class), mock(AiJobRepository.class));
        User user = User.builder().id(7L).build();

        assertDoesNotThrow(() -> service.requireReadable(user, "/uploads/music/catalog.mp3"));
        assertThrows(IllegalArgumentException.class,
                () -> service.requireReadable(user, "/uploads/audio_cache/other-user.mp3"));
    }
}
