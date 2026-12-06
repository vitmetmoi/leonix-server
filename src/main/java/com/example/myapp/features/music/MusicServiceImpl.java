package com.example.myapp.features.music;

import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.music.dto.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

/**
 * Syncs and serves free commercial-safe / UGC background music from Free To Use API v3
 * alongside categorized filtering by Tâm trạng (Mood), Thể loại (Genre), and Dùng cho (Use-Case).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class MusicServiceImpl implements MusicService {

    private final MusicCategoryRepository categoryRepository;
    private final MusicTrackRepository trackRepository;
    private final MusicTrackCategoryRepository trackCategoryRepository;
    private final MusicUserFavoriteRepository favoriteRepository;
    private final RestTemplate restTemplate;

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String DEFAULT_API_BASE = "https://api.freetouse.com/v3";

    private static final List<String> DEFAULT_MOODS = List.of(
            "Aesthetic", "Calm", "Cool", "Dramatic", "Emotional", "Energetic", "Epic", "Exciting",
            "Fun", "Happy", "Hype", "Inspiring", "Peaceful", "Powerful", "Relaxing", "Sad", "Uplifting"
    );
    private static final List<String> DEFAULT_GENRES = List.of(
            "Ambient", "Chill", "Cinematic", "Classical", "Corporate", "Dance", "Disco", "EDM",
            "Electronic", "Funky", "Hip Hop", "House", "Jazz", "Lofi", "Phonk", "Rock", "Trap",
            "Tropical", "Upbeat", "Vocal"
    );
    private static final List<String> DEFAULT_USE_CASES = List.of(
            "Action", "Adventure", "Advertising", "Christmas", "Cooking", "Drone", "Gaming",
            "Halloween", "How To", "Intro", "Kids", "Medieval", "Meditative", "Modern", "Morning",
            "Movie", "Mysterious", "Nature", "Night", "Party", "Retro", "Romantic", "Sports",
            "Summer", "Technology", "Timelapse", "Travel", "Vlog", "Wedding", "Workout"
    );

    @Override
    @Transactional
    public List<MusicCategoryDto> seedDefaultCategoriesIfEmpty() {
        List<MusicCategory> existing = categoryRepository.findAllByOrderByCategoryTypeAscDisplayOrderAscNameAsc();
        if (!existing.isEmpty()) {
            return existing.stream().map(this::mapCategory).toList();
        }

        List<MusicCategory> seeded = new ArrayList<>();
        int idx = 0;
        for (String m : DEFAULT_MOODS) {
            seeded.add(MusicCategory.builder()
                    .id("seed-mood-" + slugify(m))
                    .categoryType("MOOD")
                    .name(m)
                    .displayOrder(idx++)
                    .trackCount(0)
                    .build());
        }
        idx = 0;
        for (String g : DEFAULT_GENRES) {
            seeded.add(MusicCategory.builder()
                    .id("seed-genre-" + slugify(g))
                    .categoryType("GENRE")
                    .name(g)
                    .displayOrder(idx++)
                    .trackCount(0)
                    .build());
        }
        idx = 0;
        for (String u : DEFAULT_USE_CASES) {
            seeded.add(MusicCategory.builder()
                    .id("seed-usecase-" + slugify(u))
                    .categoryType("USE_CASE")
                    .name(u)
                    .displayOrder(idx++)
                    .trackCount(0)
                    .build());
        }
        return categoryRepository.saveAll(seeded).stream().map(this::mapCategory).toList();
    }

    @Override
    @Transactional
    public MusicCategoriesSplitResponse getPublicCategories() {
        List<MusicCategory> all = categoryRepository.findAllByOrderByCategoryTypeAscDisplayOrderAscNameAsc();
        if (all.isEmpty()) {
            seedDefaultCategoriesIfEmpty();
            all = categoryRepository.findAllByOrderByCategoryTypeAscDisplayOrderAscNameAsc();
        }

        List<MusicCategoryDto> moods = new ArrayList<>();
        List<MusicCategoryDto> genres = new ArrayList<>();
        List<MusicCategoryDto> useCases = new ArrayList<>();

        for (MusicCategory cat : all) {
            MusicCategoryDto dto = mapCategory(cat);
            switch (upper(cat.getCategoryType())) {
                case "MOOD" -> moods.add(dto);
                case "GENRE" -> genres.add(dto);
                default -> useCases.add(dto);
            }
        }

        int totalFreeActive = trackRepository.findByIsActiveTrueAndIsPremiumFalse().size();
        return MusicCategoriesSplitResponse.builder()
                .moods(moods)
                .genres(genres)
                .useCases(useCases)
                .totalTracks(totalFreeActive)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public MusicCatalogPageResponse listTracks(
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
    ) {
        boolean showInactive = Boolean.TRUE.equals(includeInactive);
        boolean showPremium = Boolean.TRUE.equals(includePremium);
        Set<String> savedIds = currentUser != null
                ? favoriteRepository.findByUserId(currentUser.getId()).stream()
                        .map(MusicUserFavorite::getTrackId)
                        .collect(Collectors.toSet())
                : Collections.emptySet();

        List<MusicTrack> all = trackRepository.findAll();
        String q = lower(query);
        String targetMood = lower(mood);
        String targetGenre = lower(genre);
        String targetUseCase = lower(useCase);

        List<MusicTrack> filtered = new ArrayList<>();
        for (MusicTrack tr : all) {
            if (!showInactive && !Boolean.TRUE.equals(tr.getIsActive())) continue;
            if (!showPremium && Boolean.TRUE.equals(tr.getIsPremium())) continue;
            if (Boolean.TRUE.equals(savedOnly) && !savedIds.contains(tr.getId())) continue;

            if (!targetMood.isEmpty() && !matchesCategoryField(tr.getMood(), tr.getMoodsJson(), targetMood)) {
                continue;
            }
            if (!targetGenre.isEmpty() && !matchesCategoryField(tr.getGenre(), tr.getGenresJson(), targetGenre)) {
                continue;
            }
            if (!targetUseCase.isEmpty() && !matchesCategoryField(tr.getPrimaryUseCase(), tr.getUseCasesJson(), targetUseCase)) {
                continue;
            }
            if (!q.isEmpty() && !matchesSearchQuery(tr, q)) {
                continue;
            }
            filtered.add(tr);
        }

        sortTracks(filtered, sortBy);

        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(100, size));
        long total = filtered.size();
        int fromIdx = Math.min(filtered.size(), safePage * safeSize);
        int toIdx = Math.min(filtered.size(), fromIdx + safeSize);

        List<MusicTrackDto> slice = filtered.subList(fromIdx, toIdx).stream()
                .map(tr -> mapTrack(tr, savedIds.contains(tr.getId())))
                .toList();

        return MusicCatalogPageResponse.builder()
                .tracks(slice)
                .total(total)
                .page(safePage)
                .size(safeSize)
                .hasMore(toIdx < filtered.size())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public MusicTrackDto getTrackById(User currentUser, String id) {
        MusicTrack track = trackRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MusicTrack", "id", id));
        boolean saved = currentUser != null
                && favoriteRepository.findByUserIdAndTrackId(currentUser.getId(), id).isPresent();
        return mapTrack(track, saved);
    }

    @Override
    @Transactional(readOnly = true)
    public MusicTrackDto suggestTrack(User currentUser, String scriptStyle, String productName) {
        List<MusicTrack> pool = trackRepository.findByIsActiveTrueAndIsPremiumFalse();
        if (pool.isEmpty()) {
            return null;
        }

        Set<String> savedIds = currentUser != null
                ? favoriteRepository.findByUserId(currentUser.getId()).stream()
                        .map(MusicUserFavorite::getTrackId)
                        .collect(Collectors.toSet())
                : Collections.emptySet();

        String text = (nonBlankOrEmpty(scriptStyle) + " " + nonBlankOrEmpty(productName)).toLowerCase(Locale.ROOT);
        List<String> targetKeywords;
        if (text.contains("tiktok") || text.contains("flash") || text.contains("sport") || text.contains("gym")) {
            targetKeywords = List.of("Energetic", "Upbeat", "House", "Advertising", "TikTok");
        } else if (text.contains("serum") || text.contains("beauty") || text.contains("kem") || text.contains("luxury")) {
            targetKeywords = List.of("Aesthetic", "Inspiring", "Chill", "Relaxing", "Beauty");
        } else if (text.contains("unbox") || text.contains("pov") || text.contains("coffee") || text.contains("cà phê")) {
            targetKeywords = List.of("Calm", "Lofi", "Acoustic", "Cooking", "Morning");
        } else if (text.contains("tech") || text.contains("tai nghe") || text.contains("demo")) {
            targetKeywords = List.of("Modern", "Electronic", "Cool", "Technology", "Advertising");
        } else if (text.contains("founder") || text.contains("review-shop")) {
            targetKeywords = List.of("Inspiring", "Corporate", "Cinematic", "Uplifting", "Commercial");
        } else {
            targetKeywords = List.of("Upbeat", "Happy", "Feel Good", "Advertising", "Vlog");
        }

        MusicTrack best = pool.get(0);
        int bestScore = -1;
        for (MusicTrack tr : pool) {
            String combined = String.join(" ",
                    nonBlankOrEmpty(tr.getMood()),
                    nonBlankOrEmpty(tr.getGenre()),
                    nonBlankOrEmpty(tr.getPrimaryUseCase()),
                    nonBlankOrEmpty(tr.getMoodsJson()),
                    nonBlankOrEmpty(tr.getGenresJson()),
                    nonBlankOrEmpty(tr.getUseCasesJson())
            ).toLowerCase(Locale.ROOT);

            int score = 0;
            for (String kw : targetKeywords) {
                if (combined.contains(kw.toLowerCase(Locale.ROOT))) {
                    score += 10;
                }
            }
            if (tr.getStaffOrder() != null && tr.getStaffOrder() > 0) score += 3;
            score += (int) Math.min(5, (tr.getPlays() != null ? tr.getPlays() : 0L) / 100_000L);

            if (score > bestScore) {
                bestScore = score;
                best = tr;
            }
        }
        return mapTrack(best, savedIds.contains(best.getId()));
    }

    @Override
    @Transactional
    public boolean toggleFavorite(User user, String trackId) {
        if (!trackRepository.existsById(trackId)) {
            throw new ResourceNotFoundException("MusicTrack", "id", trackId);
        }
        Optional<MusicUserFavorite> existing = favoriteRepository.findByUserIdAndTrackId(user.getId(), trackId);
        if (existing.isPresent()) {
            favoriteRepository.delete(existing.get());
            return false;
        }
        favoriteRepository.save(MusicUserFavorite.builder().userId(user.getId()).trackId(trackId).build());
        return true;
    }

    @Override
    @Transactional
    public MusicSyncResponse syncFromFreeToUse(MusicSyncRequest request) {
        long startMs = System.currentTimeMillis();
        MusicSyncRequest safeReq = request != null ? request : new MusicSyncRequest();
        String base = trimRightSlash(firstNonBlank(safeReq.getApiBaseUrl(), DEFAULT_API_BASE));
        boolean includePremium = Boolean.TRUE.equals(safeReq.getIncludePremium());
        boolean syncCategoryRelations = !Boolean.FALSE.equals(safeReq.getSyncCategoryRelations());
        int limit = safeReq.getLimit() != null && safeReq.getLimit() > 0 ? safeReq.getLimit() : 0;

        // 1. Fetch & upsert all Free To Use categories (Mood, Genre, Video Use-Cases)
        JsonNode catRoot = fetchApiJson(base + "/music/categories/all");
        JsonNode catData = catRoot.path("data");
        Map<String, MusicCategory> categoryById = new LinkedHashMap<>();
        int order = 0;

        if (catData.isArray()) {
            // Clear stale seed-* placeholders only once live categories arrive
            List<MusicCategory> seedPlaceholders = categoryRepository.findAll().stream()
                    .filter(c -> c.getId().startsWith("seed-"))
                    .toList();
            if (!seedPlaceholders.isEmpty()) {
                categoryRepository.deleteAll(seedPlaceholders);
            }

            Map<String, MusicCategory> existingCats = categoryRepository.findAll().stream()
                    .collect(Collectors.toMap(MusicCategory::getId, c -> c, (a, b) -> a));

            List<MusicCategory> toSave = new ArrayList<>();
            for (JsonNode cNode : catData) {
                String id = cNode.path("id").asText("").trim();
                String name = cNode.path("name").asText("").trim();
                if (id.isBlank() || name.isBlank()) continue;

                String normalizedType = normalizeCategoryType(cNode.path("type").asText(""));
                MusicCategory cat = existingCats.getOrDefault(id, MusicCategory.builder().id(id).build());
                cat.setCategoryType(normalizedType);
                cat.setName(truncate(name, 100));
                cat.setDescription(trimOrNull(cNode.path("description").asText(null)));
                cat.setThumbnailUrl(truncate(cNode.path("thumbnails").path("sm").asText(null), 500));
                cat.setViews(cNode.path("views").asLong(0L));
                cat.setDisplayOrder(order++);
                toSave.add(cat);
                categoryById.put(id, cat);
            }
            if (!toSave.isEmpty()) {
                categoryRepository.saveAll(toSave);
            }
        } else {
            for (MusicCategory c : categoryRepository.findAll()) {
                categoryById.put(c.getId(), c);
            }
        }

        // 2. Fetch full per-category track memberships concurrently to overcome list endpoint's 2-tag cap
        Map<String, LinkedHashSet<String>> trackCatIds = syncCategoryRelations
                ? fetchCategoryMemberships(base, categoryById.keySet())
                : Collections.emptyMap();

        // 3. Fetch tracks from Free To Use v3
        String tracksUrl = base + "/music/tracks/all?limit=" + limit + "&offset=0&order=release_date&sort=desc";
        JsonNode tracksRoot = fetchApiJson(tracksUrl);
        JsonNode trackData = tracksRoot.path("data");
        if (!trackData.isArray()) {
            throw new IllegalStateException("Phản hồi từ Free To Use /music/tracks/all không chứa mảng data hợp lệ.");
        }

        Map<String, MusicTrack> existingTracks = trackRepository.findAll().stream()
                .collect(Collectors.toMap(MusicTrack::getId, t -> t, (a, b) -> a));

        int created = 0;
        int updated = 0;
        int skipped = 0;
        int premiumSkipped = 0;

        List<MusicTrack> tracksToSave = new ArrayList<>();
        List<String> syncedTrackIds = new ArrayList<>();
        List<MusicTrackCategory> newJunctionRows = new ArrayList<>();

        for (JsonNode tNode : trackData) {
            String trackId = tNode.path("id").asText("").trim();
            if (trackId.isBlank()) {
                skipped++;
                continue;
            }
            boolean isPremium = tNode.path("is_premium").asBoolean(false);
            if (!includePremium && isPremium) {
                premiumSkipped++;
                continue;
            }

            String audioUrl = firstNonBlank(
                    tNode.path("files").path("mp3").asText(""),
                    tNode.path("url").asText("")
            );
            String title = tNode.path("title").asText("").trim();
            if (title.isBlank() || audioUrl == null || audioUrl.isBlank()) {
                skipped++;
                continue;
            }

            String artist = extractArtistsString(tNode);
            String cover = firstNonBlank(
                    tNode.path("thumbnails").path("sm").asText(""),
                    tNode.path("cover").asText("")
            );
            String coverMd = firstNonBlank(
                    tNode.path("thumbnails").path("md").asText(""),
                    cover
            );
            double duration = tNode.path("duration").asDouble(0.0);
            String directGenre = trimOrNull(tNode.path("genre").asText(null));

            // Collect ordered unique category IDs from track snippet + deep category scan
            LinkedHashSet<String> resolvedCatIds = new LinkedHashSet<>();
            extractCategoryIdsFromTupleList(tNode.path("categories"), resolvedCatIds);
            LinkedHashSet<String> scannedCats = trackCatIds.get(trackId);
            if (scannedCats != null) {
                resolvedCatIds.addAll(scannedCats);
            }

            List<String> moods = new ArrayList<>();
            List<String> genres = new ArrayList<>();
            if (directGenre != null && !directGenre.isBlank()) {
                genres.add(directGenre);
            }
            List<String> useCases = new ArrayList<>();

            for (String catId : resolvedCatIds) {
                MusicCategory cat = categoryById.get(catId);
                if (cat == null) continue;
                String catName = cat.getName();
                switch (upper(cat.getCategoryType())) {
                    case "MOOD" -> addUniqueIgnoreCase(moods, catName);
                    case "GENRE" -> addUniqueIgnoreCase(genres, catName);
                    case "USE_CASE" -> addUniqueIgnoreCase(useCases, catName);
                }
                newJunctionRows.add(MusicTrackCategory.builder()
                        .trackId(trackId)
                        .categoryId(catId)
                        .build());
            }

            // Fallback if category sync was disabled or name not found in categories table
            extractCategoryNamesFallback(tNode.path("categories"), categoryById, moods, genres, useCases);

            List<String> tags = extractTagStrings(tNode.path("tags"));
            List<Integer> waveform = extractIntList(tNode.path("waveform"), 300);

            boolean isNew = !existingTracks.containsKey(trackId);
            MusicTrack entity = existingTracks.getOrDefault(trackId, MusicTrack.builder().id(trackId).build());
            if (isNew) {
                entity.setIsActive(true);
                created++;
            } else {
                updated++;
            }

            entity.setSource("FREETOUSE");
            entity.setTitle(truncate(title, 255));
            entity.setArtist(truncate(firstNonBlank(artist, "Unknown Artist"), 255));
            entity.setCoverUrl(truncate(cover, 500));
            entity.setCoverMdUrl(truncate(coverMd, 500));
            entity.setAudioUrl(truncate(audioUrl, 500));
            entity.setDuration(duration);
            entity.setMood(!moods.isEmpty() ? truncate(moods.get(0), 120) : null);
            entity.setGenre(!genres.isEmpty() ? truncate(genres.get(0), 120) : null);
            entity.setPrimaryUseCase(!useCases.isEmpty() ? truncate(useCases.get(0), 120) : null);
            entity.setMoodsJson(writeJson(moods, "[]"));
            entity.setGenresJson(writeJson(genres, "[]"));
            entity.setUseCasesJson(writeJson(useCases, "[]"));
            entity.setTagsJson(writeJson(tags, "[]"));
            entity.setWaveformJson(writeJson(waveform, "[]"));
            entity.setIsPremium(isPremium);
            entity.setStaffOrder(tNode.path("staff_order").asInt(0));
            entity.setViews(tNode.path("views").asLong(0L));
            entity.setPlays(tNode.path("plays").asLong(0L));
            entity.setLikes(tNode.path("likes").asLong(0L));
            entity.setDownloads(tNode.path("downloads").asLong(0L));
            entity.setReleaseDate(parseIsoDate(tNode.path("release_date").asText(null)));
            entity.setAttributionText(truncate(
                    String.format("Music from Free To Use (https://freetouse.com/music) · %s by %s",
                            entity.getTitle(), entity.getArtist()),
                    500
            ));

            tracksToSave.add(entity);
            syncedTrackIds.add(trackId);
        }

        if (!tracksToSave.isEmpty()) {
            trackRepository.saveAll(tracksToSave);
            for (int i = 0; i < syncedTrackIds.size(); i += 500) {
                trackCategoryRepository.deleteByTrackIdIn(
                        syncedTrackIds.subList(i, Math.min(syncedTrackIds.size(), i + 500))
                );
            }
            trackCategoryRepository.flush();
            if (!newJunctionRows.isEmpty()) {
                trackCategoryRepository.saveAll(newJunctionRows);
            }
        }

        recalculateCategoryCounts();

        long elapsed = System.currentTimeMillis() - startMs;
        int totalStored = (int) trackRepository.count();

        return MusicSyncResponse.builder()
                .source(base)
                .categoriesSynced(categoryById.size())
                .tracksCreated(created)
                .tracksUpdated(updated)
                .tracksSkipped(skipped)
                .premiumSkipped(premiumSkipped)
                .totalStoredTracks(totalStored)
                .durationMs(elapsed)
                .build();
    }

    @Override
    @Transactional
    public MusicTrackDto adminSaveTrack(SaveMusicTrackRequest request) {
        String id = trimOrNull(request.getId());
        boolean isNew = (id == null);
        if (isNew) {
            id = UUID.randomUUID().toString();
        }

        MusicTrack track = trackRepository.findById(id)
                .orElse(MusicTrack.builder().id(id).source("MANUAL").isActive(true).isPremium(false).build());

        track.setTitle(truncate(request.getTitle().trim(), 255));
        track.setArtist(truncate(request.getArtist().trim(), 255));
        track.setCoverUrl(truncate(trimOrNull(request.getCover()), 500));
        track.setCoverMdUrl(truncate(trimOrNull(request.getCover()), 500));
        track.setAudioUrl(truncate(request.getUrl().trim(), 500));
        track.setDuration(request.getDuration() != null ? request.getDuration() : 0.0);

        List<String> moods = normalizeStringList(request.getMoods(), request.getMood());
        List<String> genres = normalizeStringList(request.getGenres(), request.getGenre());
        List<String> useCases = normalizeStringList(request.getUseCases(), request.getPrimaryUseCase());

        track.setMood(!moods.isEmpty() ? truncate(moods.get(0), 120) : null);
        track.setGenre(!genres.isEmpty() ? truncate(genres.get(0), 120) : null);
        track.setPrimaryUseCase(!useCases.isEmpty() ? truncate(useCases.get(0), 120) : null);
        track.setMoodsJson(writeJson(moods, "[]"));
        track.setGenresJson(writeJson(genres, "[]"));
        track.setUseCasesJson(writeJson(useCases, "[]"));
        track.setTagsJson(writeJson(request.getTags() != null ? request.getTags() : Collections.emptyList(), "[]"));
        track.setWaveformJson(writeJson(request.getWaveform() != null ? request.getWaveform() : Collections.emptyList(), "[]"));
        if (request.getIsPremium() != null) track.setIsPremium(request.getIsPremium());
        if (request.getIsActive() != null) track.setIsActive(request.getIsActive());
        track.setAttributionText(firstNonBlank(
                trimOrNull(request.getAttributionText()),
                String.format("Music from Free To Use (https://freetouse.com/music) · %s by %s",
                        track.getTitle(), track.getArtist())
        ));
        if (track.getReleaseDate() == null) {
            track.setReleaseDate(LocalDateTime.now());
        }

        MusicTrack saved = trackRepository.save(track);
        recalculateCategoryCounts();
        return mapTrack(saved, false);
    }

    @Override
    @Transactional
    public void adminToggleTrackStatus(String id, boolean isActive) {
        MusicTrack track = trackRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MusicTrack", "id", id));
        track.setIsActive(isActive);
        trackRepository.save(track);
        recalculateCategoryCounts();
    }

    @Override
    @Transactional
    public void adminDeleteTrack(String id) {
        MusicTrack track = trackRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MusicTrack", "id", id));
        trackCategoryRepository.deleteByTrackId(id);
        trackRepository.delete(track);
        recalculateCategoryCounts();
    }

    private void recalculateCategoryCounts() {
        List<MusicTrack> activeFreeTracks = trackRepository.findByIsActiveTrueAndIsPremiumFalse();
        List<MusicCategory> categories = categoryRepository.findAll();
        for (MusicCategory cat : categories) {
            String target = lower(cat.getName());
            int count = 0;
            for (MusicTrack tr : activeFreeTracks) {
                boolean matches = switch (upper(cat.getCategoryType())) {
                    case "MOOD" -> matchesCategoryField(tr.getMood(), tr.getMoodsJson(), target);
                    case "GENRE" -> matchesCategoryField(tr.getGenre(), tr.getGenresJson(), target);
                    default -> matchesCategoryField(tr.getPrimaryUseCase(), tr.getUseCasesJson(), target);
                };
                if (matches) count++;
            }
            cat.setTrackCount(count);
        }
        categoryRepository.saveAll(categories);
    }

    private Map<String, LinkedHashSet<String>> fetchCategoryMemberships(String base, Collection<String> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) return Collections.emptyMap();
        ConcurrentHashMap<String, LinkedHashSet<String>> memberships = new ConcurrentHashMap<>();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (String catId : categoryIds) {
                if (catId.startsWith("seed-")) continue;
                futures.add(pool.submit(() -> {
                    try {
                        JsonNode res = fetchApiJson(base + "/music/categories/" + catId + "/tracks?limit=0&offset=0");
                        JsonNode data = res.path("data");
                        if (data.isArray()) {
                            for (JsonNode item : data) {
                                String tId = item.path("id").asText("").trim();
                                if (!tId.isBlank()) {
                                    memberships.computeIfAbsent(tId, k -> new LinkedHashSet<>()).add(catId);
                                }
                            }
                        }
                    } catch (Exception ex) {
                        log.debug("Failed syncing track list for category {}: {}", catId, ex.getMessage());
                    }
                }));
            }
            for (Future<?> f : futures) {
                try {
                    f.get(45, TimeUnit.SECONDS);
                } catch (Exception ignored) {
                }
            }
        } finally {
            pool.shutdownNow();
        }
        return memberships;
    }

    protected JsonNode fetchApiJson(String url) {
        URI uri = URI.create(url.trim());
        String scheme = uri.getScheme();
        if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException("URL API âm nhạc không hợp lệ: " + url);
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        headers.set("User-Agent", "LeoNix-MusicSync/1.0");
        ResponseEntity<String> resp = restTemplate.exchange(uri, HttpMethod.GET, new HttpEntity<>(headers), String.class);
        if (!resp.getStatusCode().is2xxSuccessful() || resp.getBody() == null) {
            throw new IllegalStateException("Free To Use API trả lỗi HTTP " + resp.getStatusCode().value());
        }
        try {
            return MAPPER.readTree(resp.getBody());
        } catch (Exception ex) {
            throw new IllegalStateException("Không parse được JSON từ Free To Use API: " + ex.getMessage(), ex);
        }
    }

    private String normalizeCategoryType(String rawType) {
        String lower = lower(rawType);
        if (lower.equals("mood") || lower.equals("moods")) return "MOOD";
        if (lower.equals("genre") || lower.equals("genres")) return "GENRE";
        return "USE_CASE";
    }

    private String extractArtistsString(JsonNode trackNode) {
        JsonNode artistsNode = trackNode.path("artists");
        if (artistsNode.isArray() && !artistsNode.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (JsonNode entry : artistsNode) {
                if (entry.isArray() && entry.size() >= 2) {
                    String name = entry.get(1).path("name").asText("").trim();
                    if (!name.isBlank()) names.add(name);
                } else if (entry.isObject()) {
                    String name = entry.path("name").asText("").trim();
                    if (!name.isBlank()) names.add(name);
                } else if (entry.isTextual() && !entry.asText().isBlank()) {
                    names.add(entry.asText().trim());
                }
            }
            if (!names.isEmpty()) return String.join(", ", names);
        }
        return trimOrNull(trackNode.path("artist").asText(null));
    }

    private void extractCategoryIdsFromTupleList(JsonNode categoriesNode, Set<String> out) {
        if (!categoriesNode.isArray()) return;
        for (JsonNode entry : categoriesNode) {
            JsonNode obj = (entry.isArray() && entry.size() >= 2) ? entry.get(1) : entry;
            if (obj.isObject()) {
                String catId = obj.path("id").asText("").trim();
                if (!catId.isBlank()) out.add(catId);
            }
        }
    }

    private void extractCategoryNamesFallback(
            JsonNode categoriesNode,
            Map<String, MusicCategory> categoryById,
            List<String> moods,
            List<String> genres,
            List<String> useCases
    ) {
        if (!categoriesNode.isArray()) return;
        for (JsonNode entry : categoriesNode) {
            JsonNode obj = (entry.isArray() && entry.size() >= 2) ? entry.get(1) : entry;
            if (!obj.isObject()) continue;
            String catId = obj.path("id").asText("").trim();
            String catName = obj.path("name").asText("").trim();
            if (catName.isBlank()) continue;
            MusicCategory known = categoryById.get(catId);
            if (known != null) continue; // Already processed cleanly via resolvedCatIds
            if (DEFAULT_MOODS.stream().anyMatch(m -> m.equalsIgnoreCase(catName))) {
                addUniqueIgnoreCase(moods, catName);
            } else if (DEFAULT_GENRES.stream().anyMatch(g -> g.equalsIgnoreCase(catName))) {
                addUniqueIgnoreCase(genres, catName);
            } else {
                addUniqueIgnoreCase(useCases, catName);
            }
        }
    }

    private List<String> extractTagStrings(JsonNode tagsNode) {
        if (!tagsNode.isArray()) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        for (JsonNode entry : tagsNode) {
            String val = (entry.isArray() && entry.size() >= 2)
                    ? entry.get(1).asText("").trim()
                    : entry.asText("").trim();
            if (!val.isBlank()) out.add(val);
        }
        return out;
    }

    private List<Integer> extractIntList(JsonNode waveNode, int maxItems) {
        if (!waveNode.isArray()) return Collections.emptyList();
        List<Integer> out = new ArrayList<>();
        for (JsonNode n : waveNode) {
            if (out.size() >= maxItems) break;
            if (n.isNumber()) out.add(n.asInt());
        }
        return out;
    }

    private LocalDateTime parseIsoDate(String raw) {
        if (raw == null || raw.isBlank()) return LocalDateTime.now();
        try {
            return LocalDateTime.ofInstant(Instant.parse(raw.trim()), ZoneOffset.UTC);
        } catch (Exception e) {
            return LocalDateTime.now();
        }
    }

    private boolean matchesCategoryField(String primary, String jsonArray, String targetLower) {
        if (primary != null && primary.trim().toLowerCase(Locale.ROOT).equals(targetLower)) {
            return true;
        }
        for (String item : readStringList(jsonArray)) {
            if (item.trim().toLowerCase(Locale.ROOT).equals(targetLower)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesSearchQuery(MusicTrack tr, String q) {
        return lower(tr.getTitle()).contains(q)
                || lower(tr.getArtist()).contains(q)
                || lower(tr.getGenre()).contains(q)
                || lower(tr.getMood()).contains(q)
                || lower(tr.getPrimaryUseCase()).contains(q)
                || lower(tr.getMoodsJson()).contains(q)
                || lower(tr.getGenresJson()).contains(q)
                || lower(tr.getUseCasesJson()).contains(q)
                || lower(tr.getTagsJson()).contains(q);
    }

    private void sortTracks(List<MusicTrack> list, String sortBy) {
        String key = lower(sortBy);
        switch (key) {
            case "newest", "release_date" -> list.sort((a, b) -> {
                LocalDateTime da = a.getReleaseDate() != null ? a.getReleaseDate() : LocalDateTime.MIN;
                LocalDateTime db = b.getReleaseDate() != null ? b.getReleaseDate() : LocalDateTime.MIN;
                return db.compareTo(da);
            });
            case "featured", "staff_order" -> list.sort((a, b) ->
                    Integer.compare(b.getStaffOrder() != null ? b.getStaffOrder() : 0,
                            a.getStaffOrder() != null ? a.getStaffOrder() : 0));
            default -> list.sort((a, b) -> {
                long pa = a.getPlays() != null ? a.getPlays() : 0L;
                long pb = b.getPlays() != null ? b.getPlays() : 0L;
                int cmp = Long.compare(pb, pa);
                if (cmp != 0) return cmp;
                return lower(a.getTitle()).compareTo(lower(b.getTitle()));
            });
        }
    }

    private MusicCategoryDto mapCategory(MusicCategory cat) {
        return MusicCategoryDto.builder()
                .id(cat.getId())
                .type(cat.getCategoryType())
                .name(cat.getName())
                .description(cat.getDescription())
                .thumbnailUrl(cat.getThumbnailUrl())
                .views(cat.getViews())
                .trackCount(cat.getTrackCount())
                .build();
    }

    private MusicTrackDto mapTrack(MusicTrack tr, boolean saved) {
        return MusicTrackDto.builder()
                .id(tr.getId())
                .source(tr.getSource())
                .title(tr.getTitle())
                .artist(tr.getArtist())
                .cover(tr.getCoverUrl())
                .coverMd(tr.getCoverMdUrl())
                .url(tr.getAudioUrl())
                .duration(tr.getDuration())
                .genre(tr.getGenre())
                .mood(tr.getMood())
                .primaryUseCase(tr.getPrimaryUseCase())
                .moods(readStringList(tr.getMoodsJson()))
                .genres(readStringList(tr.getGenresJson()))
                .useCases(readStringList(tr.getUseCasesJson()))
                .tags(readStringList(tr.getTagsJson()))
                .waveform(readIntList(tr.getWaveformJson()))
                .isPremium(tr.getIsPremium())
                .isActive(tr.getIsActive())
                .staffOrder(tr.getStaffOrder())
                .views(tr.getViews())
                .plays(tr.getPlays())
                .likes(tr.getLikes())
                .downloads(tr.getDownloads())
                .releaseDate(tr.getReleaseDate())
                .attributionText(tr.getAttributionText())
                .saved(saved)
                .build();
    }

    private List<String> normalizeStringList(List<String> list, String single) {
        List<String> out = new ArrayList<>();
        if (single != null && !single.isBlank()) addUniqueIgnoreCase(out, single.trim());
        if (list != null) {
            for (String item : list) {
                if (item != null && !item.isBlank()) addUniqueIgnoreCase(out, item.trim());
            }
        }
        return out;
    }

    private void addUniqueIgnoreCase(List<String> target, String candidate) {
        for (String existing : target) {
            if (existing.equalsIgnoreCase(candidate)) return;
        }
        target.add(candidate);
    }

    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) return Collections.emptyList();
        try {
            return MAPPER.readValue(json, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private List<Integer> readIntList(String json) {
        if (json == null || json.isBlank()) return Collections.emptyList();
        try {
            return MAPPER.readValue(json, new TypeReference<List<Integer>>() {});
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private String writeJson(Object obj, String fallback) {
        try {
            return MAPPER.writeValueAsString(obj);
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String trimRightSlash(String s) {
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    private static String trimOrNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) return c.trim();
        }
        return null;
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String lower(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }

    private static String upper(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT);
    }

    private static String nonBlankOrEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private static String slugify(String s) {
        return lower(s).replaceAll("[^a-z0-9]+", "-");
    }
}
