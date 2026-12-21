package com.example.myapp.features.music;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.music.dto.*;

import java.util.List;

public interface MusicService {
    MusicCategoriesSplitResponse getPublicCategories();

    MusicCatalogPageResponse listTracks(
            User currentUser,
            String query,
            String mood,
            String genre,
            String useCase,
            String sortBy,
            Boolean savedOnly,
            Boolean includeInactive,
            Boolean includePremium,
            int page,
            int size
    );

    MusicTrackDto getTrackById(User currentUser, String id);

    MusicTrackDto suggestTrack(User currentUser, String scriptStyle, String productName);

    boolean toggleFavorite(User user, String trackId);

    MusicSyncResponse syncFromFreeToUse(MusicSyncRequest request);

    MusicTrackDto adminSaveTrack(SaveMusicTrackRequest request);

    void adminToggleTrackStatus(String id, boolean isActive);

    void adminDeleteTrack(String id);

    List<MusicCategoryDto> seedDefaultCategoriesIfEmpty();
}
