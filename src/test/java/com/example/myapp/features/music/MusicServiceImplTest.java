package com.example.myapp.features.music;

import com.example.myapp.features.music.dto.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MusicServiceImplTest {

    @Mock
    private MusicCategoryRepository categoryRepository;
    @Mock
    private MusicTrackRepository trackRepository;
    @Mock
    private MusicTrackCategoryRepository trackCategoryRepository;
    @Mock
    private MusicUserFavoriteRepository favoriteRepository;
    @Mock
    private RestTemplate restTemplate;

    private MusicServiceImpl musicService;

    @BeforeEach
    void setUp() {
        musicService = new MusicServiceImpl(
                categoryRepository, trackRepository, trackCategoryRepository, favoriteRepository, restTemplate
        );
    }

    @Test
    void syncFromFreeToUse_splitsCategoriesAndStoresNormalizedTrack() {
        String categoriesJson = """
                {
                  "ok": true,
                  "data": [
                    {"id":"mood-1","type":"Mood","name":"Inspiring","thumbnails":{"sm":"https://img/m1.webp"},"views":100},
                    {"id":"genre-1","type":"Genre","name":"Electronic","thumbnails":{"sm":"https://img/g1.webp"},"views":200},
                    {"id":"use-1","type":"Video","name":"Drone","thumbnails":{"sm":"https://img/u1.webp"},"views":300}
                  ]
                }
                """;
        String tracksJson = """
                {
                  "ok": true,
                  "data": [
                    {
                      "id": "60974ab4-afa7-211d-3ffc-09fdbaff8e58",
                      "title": "Enlivening",
                      "artists": [[0, {"id":"art-1","name":"Pufino"}]],
                      "genre": "Electronic",
                      "is_premium": false,
                      "duration": 152.82352,
                      "views": 148993,
                      "plays": 1225475,
                      "likes": 447,
                      "downloads": 180607,
                      "staff_order": 139,
                      "release_date": "2023-04-17T00:00:00.000Z",
                      "waveform": [83, 75, 80, 81],
                      "categories": [
                        [0, {"id":"mood-1","name":"Inspiring"}],
                        [1, {"id":"use-1","name":"Drone"}]
                      ],
                      "tags": [[0, "piano"], [1, "hopeful"]],
                      "thumbnails": {
                        "sm": "https://eu.data.freetouse.com/music/tracks/60974ab4-afa7-211d-3ffc-09fdbaff8e58/cover/webp/sm/cover-sm.webp",
                        "md": "https://eu.data.freetouse.com/music/tracks/60974ab4-afa7-211d-3ffc-09fdbaff8e58/cover/webp/md/cover-md.webp"
                      },
                      "files": {
                        "mp3": "https://eu.data.freetouse.com/music/tracks/60974ab4-afa7-211d-3ffc-09fdbaff8e58/file/mp3/file.mp3"
                      }
                    },
                    {
                      "id": "prem-1",
                      "title": "Premium Track",
                      "artists": [[0, {"id":"art-2","name":"VIP"}]],
                      "is_premium": true,
                      "duration": 100.0,
                      "files": {"mp3": "https://eu.data.freetouse.com/vip.mp3"}
                    }
                  ]
                }
                """;

        when(categoryRepository.findAll()).thenReturn(Collections.emptyList());
        when(trackRepository.findAll()).thenReturn(Collections.emptyList());
        when(trackRepository.findByIsActiveTrueAndIsPremiumFalse()).thenReturn(Collections.emptyList());
        when(trackRepository.count()).thenReturn(1L);

        when(restTemplate.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(String.class)))
                .thenAnswer(inv -> {
                    String u = inv.getArgument(0).toString();
                    if (u.contains("/music/categories/all")) {
                        return new ResponseEntity<>(categoriesJson, HttpStatus.OK);
                    }
                    if (u.contains("/music/tracks/all")) {
                        return new ResponseEntity<>(tracksJson, HttpStatus.OK);
                    }
                    return new ResponseEntity<>("{\"ok\":true,\"data\":[]}", HttpStatus.OK);
                });

        MusicSyncRequest req = MusicSyncRequest.builder()
                .includePremium(false)
                .syncCategoryRelations(false)
                .build();

        MusicSyncResponse res = musicService.syncFromFreeToUse(req);

        assertEquals(3, res.getCategoriesSynced());
        assertEquals(1, res.getTracksCreated());
        assertEquals(1, res.getPremiumSkipped());
        verify(trackRepository, times(1)).saveAll(argThat(iterable -> {
            List<MusicTrack> saved = new ArrayList<>();
            iterable.forEach(saved::add);
            if (saved.size() != 1) return false;
            MusicTrack t = saved.get(0);
            return "Enlivening".equals(t.getTitle())
                    && "Pufino".equals(t.getArtist())
                    && "Electronic".equals(t.getGenre())
                    && "Inspiring".equals(t.getMood())
                    && "Drone".equals(t.getPrimaryUseCase())
                    && t.getWaveformJson().contains("83");
        }));
    }

    @Test
    void listTracks_filtersBySplitMoodGenreAndUseCase() {
        MusicTrack enlivening = MusicTrack.builder()
                .id("t1")
                .title("Enlivening")
                .artist("Pufino")
                .audioUrl("https://eu.data.freetouse.com/1.mp3")
                .duration(152.8)
                .genre("Electronic")
                .mood("Inspiring")
                .primaryUseCase("Drone")
                .moodsJson("[\"Inspiring\",\"Peaceful\"]")
                .genresJson("[\"Electronic\",\"Cinematic\"]")
                .useCasesJson("[\"Drone\",\"Timelapse\"]")
                .tagsJson("[\"piano\"]")
                .waveformJson("[83,75]")
                .isActive(true)
                .isPremium(false)
                .plays(1000L)
                .build();
        MusicTrack calmLofi = MusicTrack.builder()
                .id("t2")
                .title("Rainy Cafe")
                .artist("Lukrembo")
                .audioUrl("https://eu.data.freetouse.com/2.mp3")
                .duration(110.0)
                .genre("Lofi")
                .mood("Calm")
                .primaryUseCase("Cooking")
                .moodsJson("[\"Calm\"]")
                .genresJson("[\"Lofi\"]")
                .useCasesJson("[\"Cooking\"]")
                .isActive(true)
                .isPremium(false)
                .plays(500L)
                .build();

        when(trackRepository.findAll()).thenReturn(List.of(enlivening, calmLofi));

        MusicCatalogPageResponse res = musicService.listTracks(
                null, null, "Peaceful", "Cinematic", "Timelapse", "popular", false, false, false, 0, 20
        );

        assertEquals(1L, res.getTotal());
        assertEquals("Enlivening", res.getTracks().get(0).getTitle());
    }
}
