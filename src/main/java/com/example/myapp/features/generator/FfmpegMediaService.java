package com.example.myapp.features.generator;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Server-side FFmpeg / FFprobe media processing service for LeoNix Sales Video Studio:
 * - Caches Free To Use / public BGM tracks into uploads/music/
 * - Mixes BGM into completed scene MP4s using -c:v copy and clean audio ducking (amix normalize=0)
 * - Concatenates multi-scene storyboards into a single seamless final MP4 with continuous BGM
 */
@Service
@Slf4j
public class FfmpegMediaService {

    private static final double MIN_ACTIVE_VOLUME = 0.005;
    private static final double DEFAULT_DURATION_SECONDS = 8.0;
    private static final int DEFAULT_MAX_INPUTS = 32;
    private static final double DEFAULT_MAX_TOTAL_DURATION_SECONDS = 600.0;
    private static final int DEFAULT_MAX_COMMAND_OUTPUT_BYTES = 64 * 1024;

    private final RestTemplate restTemplate;
    private final String uploadDir;
    private final boolean ffmpegEnabled;
    private final String configuredFfmpegPath;
    private final String configuredFfprobePath;
    private final long timeoutSeconds;
    private final int maxInputs;
    private final double maxTotalDurationSeconds;
    private final java.util.concurrent.Semaphore commandSlots;
    private final CommandRunner commandRunner;

    private volatile String cachedFfmpegBinary;
    private volatile String cachedFfprobeBinary;
    private volatile Boolean cachedAvailability;

    @Autowired
    public FfmpegMediaService(
            RestTemplate restTemplate,
            @Value("${app.upload.dir:uploads}") String uploadDir,
            @Value("${app.ffmpeg.enabled:true}") boolean ffmpegEnabled,
            @Value("${app.ffmpeg.path:ffmpeg}") String configuredFfmpegPath,
            @Value("${app.ffmpeg.ffprobe-path:ffprobe}") String configuredFfprobePath,
            @Value("${app.ffmpeg.timeout-seconds:120}") long timeoutSeconds,
            @Value("${app.ffmpeg.max-inputs:32}") int maxInputs,
            @Value("${app.ffmpeg.max-total-duration-seconds:600}") double maxTotalDurationSeconds,
            @Value("${app.ffmpeg.max-concurrent-commands:2}") int maxConcurrentCommands
    ) {
        this(
                restTemplate,
                uploadDir,
                ffmpegEnabled,
                configuredFfmpegPath,
                configuredFfprobePath,
                timeoutSeconds,
                maxInputs,
                maxTotalDurationSeconds,
                maxConcurrentCommands,
                FfmpegMediaService::executeOsCommand
        );
    }

    FfmpegMediaService(
            RestTemplate restTemplate,
            String uploadDir,
            boolean ffmpegEnabled,
            String configuredFfmpegPath,
            String configuredFfprobePath,
            long timeoutSeconds,
            CommandRunner commandRunner
    ) {
        this(restTemplate, uploadDir, ffmpegEnabled, configuredFfmpegPath, configuredFfprobePath,
                timeoutSeconds, DEFAULT_MAX_INPUTS, DEFAULT_MAX_TOTAL_DURATION_SECONDS, 2, commandRunner);
    }

    FfmpegMediaService(
            RestTemplate restTemplate,
            String uploadDir,
            boolean ffmpegEnabled,
            String configuredFfmpegPath,
            String configuredFfprobePath,
            long timeoutSeconds,
            int maxInputs,
            double maxTotalDurationSeconds,
            int maxConcurrentCommands,
            CommandRunner commandRunner
    ) {
        this.restTemplate = restTemplate;
        this.uploadDir = (uploadDir == null || uploadDir.isBlank()) ? "uploads" : uploadDir;
        this.ffmpegEnabled = ffmpegEnabled;
        this.configuredFfmpegPath = configuredFfmpegPath;
        this.configuredFfprobePath = configuredFfprobePath;
        this.timeoutSeconds = Math.max(15L, timeoutSeconds);
        this.maxInputs = Math.max(1, maxInputs);
        this.maxTotalDurationSeconds = Math.max(1.0, maxTotalDurationSeconds);
        this.commandSlots = new java.util.concurrent.Semaphore(Math.max(1, maxConcurrentCommands));
        this.commandRunner = commandRunner;
    }

    public record MixOutcome(boolean success, String outputUrl, String errorMessage) {
        public static MixOutcome ok(String outputUrl) {
            return new MixOutcome(true, outputUrl, null);
        }

        public static MixOutcome fail(String errorMessage) {
            return new MixOutcome(false, null, errorMessage);
        }
    }

    record CommandResult(int exitCode, String output) {}

    @FunctionalInterface
    interface CommandRunner {
        CommandResult run(List<String> command, long timeoutSeconds) throws IOException, InterruptedException;
    }

    public record VideoStreamInfo(int width, int height, boolean hasAudio, double durationSeconds) {}

    public record DubAudioSegment(String audioUrl, double startSec, double endSec, String text) {}

    public record DubRenderSpec(
            String mediaUrl,
            String mode,
            List<DubAudioSegment> segments,
            boolean muteOriginalAudio,
            boolean removeVocals,
            double originalVolume,
            double voiceVolume,
            String musicUrl,
            String trackId,
            double bgmVolume,
            boolean burnSubtitles,
            String aspectRatio,
            String resolution,
            boolean karaokeHighlight,
            String fontName,
            int fontSizePct,
            String textColorHex,
            String highlightColorHex,
            String outlineColorHex,
            int outlineThickness,
            boolean roundedBox,
            boolean uppercase,
            int positionPct,
            String outputStem
    ) {}

    public record AiEditorClipSpec(
            String mediaUrl,
            boolean image,
            double startSec,
            double endSec,
            String overlayText,
            String voiceoverAudioUrl
    ) {}

    public record AiEditorTimelineSpec(
            List<AiEditorClipSpec> clips,
            String targetAspectRatio,
            boolean keepOriginalAudio,
            boolean burnSubtitles,
            String musicUrl,
            String trackId,
            double bgmVolume,
            String outputStem
    ) {}

    /**
     * Returns true when FFmpeg & FFprobe are enabled and respond cleanly on this host.
     */
    public boolean isAvailable() {
        if (!ffmpegEnabled) {
            return false;
        }
        Boolean cached = this.cachedAvailability;
        if (cached != null) {
            return cached;
        }
        String ffmpeg = resolveFfmpegBinary();
        String ffprobe = resolveFfprobeBinary();
        boolean available = probeBinary(ffmpeg) && probeBinary(ffprobe);
        if (available) {
            this.cachedAvailability = true;
        } else {
            log.warn("FFmpeg or FFprobe unavailable (ffmpeg={}, ffprobe={}); audio mixing disabled", ffmpeg, ffprobe);
        }
        return available;
    }

    /**
     * Mixes background music into an already downloaded local scene video.
     * Uses -c:v copy so video frames remain lossless and processing stays fast.
     */
    public MixOutcome mixBackgroundMusic(
            String videoUrl,
            String musicUrl,
            String trackId,
            double bgmVolume,
            String outputStem
    ) {
        if (!ffmpegEnabled) {
            return MixOutcome.fail("FFmpeg mixing is disabled in configuration");
        }
        if (videoUrl == null || videoUrl.isBlank()) {
            return MixOutcome.fail("Missing source video URL");
        }
        if (musicUrl == null || musicUrl.isBlank()) {
            return MixOutcome.fail("Missing background music URL");
        }

        double clampedVolume = clampVolume(bgmVolume);
        if (clampedVolume < MIN_ACTIVE_VOLUME) {
            Path existingLocal = resolveLocalUploadPath(videoUrl);
            return existingLocal != null
                    ? MixOutcome.ok(toPublicUploadUrl(existingLocal))
                    : MixOutcome.ok(videoUrl);
        }

        if (!isAvailable()) {
            return MixOutcome.fail("FFmpeg / FFprobe binary is not available on server");
        }

        Path videoPath = resolveLocalUploadPath(videoUrl);
        if (videoPath == null || !Files.isRegularFile(videoPath)) {
            return MixOutcome.fail("Local video file not found for mixing: " + videoUrl);
        }

        Path musicPath;
        try {
            musicPath = ensureMusicCached(musicUrl, trackId);
        } catch (Exception ex) {
            log.warn("Could not cache BGM track {}: {}", musicUrl, ex.getMessage());
            return MixOutcome.fail("Không tải được file nhạc nền: " + ex.getMessage());
        }

        Path mediaDir = getUploadRoot().resolve("media").normalize();
        try {
            Files.createDirectories(mediaDir);
        } catch (IOException ex) {
            return MixOutcome.fail("Cannot create media directory: " + ex.getMessage());
        }

        String safeStem = sanitizeStem(outputStem, "scene");
        String uniqueSuffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String targetFileName = "mixed_" + safeStem + "_" + uniqueSuffix + ".mp4";
        Path targetPath = mediaDir.resolve(targetFileName);
        Path tmpOut = mediaDir.resolve(".tmp_" + targetFileName);

        try {
            VideoStreamInfo info = inspectVideo(videoPath);
            double duration = info.durationSeconds() > 0.2 ? info.durationSeconds() : DEFAULT_DURATION_SECONDS;
            double fadeIn = Math.min(0.6, Math.max(0.1, duration * 0.1));
            double fadeOut = Math.min(1.2, Math.max(0.2, duration * 0.15));
            double fadeOutStart = Math.max(fadeIn, duration - fadeOut);

            String filterComplex = info.hasAudio()
                    ? String.format(
                            Locale.US,
                            "[1:a]volume=%.3f,afade=t=in:st=0:d=%.2f,afade=t=out:st=%.2f:d=%.2f[bgm];"
                                    + "[0:a]volume=1.0[orig];"
                                    + "[orig][bgm]amix=inputs=2:duration=first:dropout_transition=2:normalize=0[aout]",
                            clampedVolume, fadeIn, fadeOutStart, fadeOut
                    )
                    : String.format(
                            Locale.US,
                            "[1:a]volume=%.3f,afade=t=in:st=0:d=%.2f,afade=t=out:st=%.2f:d=%.2f[aout]",
                            clampedVolume, fadeIn, fadeOutStart, fadeOut
                    );

            List<String> cmd = List.of(
                    resolveFfmpegBinary(),
                    "-y",
                    "-hide_banner",
                    "-loglevel", "error",
                    "-i", videoPath.toString(),
                    "-stream_loop", "-1",
                    "-i", musicPath.toString(),
                    "-filter_complex", filterComplex,
                    "-map", "0:v:0",
                    "-map", "[aout]",
                    "-c:v", "copy",
                    "-c:a", "aac",
                    "-b:a", "192k",
                    "-movflags", "+faststart",
                    "-shortest",
                    tmpOut.toString()
            );

            CommandResult res = runCommand(cmd, timeoutSeconds);
            if (res.exitCode() != 0 || !Files.isRegularFile(tmpOut) || Files.size(tmpOut) < 1024) {
                log.warn("FFmpeg audio mix failed (exit={}): {}", res.exitCode(), res.output());
                return MixOutcome.fail("FFmpeg mix thất bại: " + truncate(res.output(), 220));
            }

            Files.move(tmpOut, targetPath, StandardCopyOption.REPLACE_EXISTING);
            String publicUrl = "/uploads/media/" + targetFileName;
            log.info("Mixed BGM (vol={}) into video {} -> {}", clampedVolume, targetFileName, publicUrl);
            return MixOutcome.ok(publicUrl);
        } catch (Exception ex) {
            log.warn("Exception during FFmpeg mix: {}", ex.getMessage());
            return MixOutcome.fail("Lỗi ghép nhạc FFmpeg: " + ex.getMessage());
        } finally {
            deleteQuietly(tmpOut);
        }
    }

    /**
     * Concatenates multiple completed scene MP4s in order and applies continuous BGM if supplied.
     */
    public MixOutcome exportConcatenatedVideo(
            List<String> sceneVideoUrls,
            String musicUrl,
            String trackId,
            double bgmVolume,
            String storyboardUuid
    ) {
        if (!ffmpegEnabled) {
            return MixOutcome.fail("FFmpeg is disabled in configuration");
        }
        if (sceneVideoUrls == null || sceneVideoUrls.isEmpty()) {
            return MixOutcome.fail("Chưa có cảnh video hoàn thành để ghép");
        }
        if (sceneVideoUrls.size() > maxInputs) {
            return MixOutcome.fail("Quá nhiều cảnh video (tối đa " + maxInputs + ")");
        }
        if (!isAvailable()) {
            return MixOutcome.fail("FFmpeg / FFprobe binary chưa sẵn sàng trên máy chủ");
        }

        List<Path> scenePaths = new ArrayList<>();
        double totalSceneDuration = 0.0;
        try {
            for (String url : sceneVideoUrls) {
                Path resolved = resolveOrCacheInputMedia(url);
                if (resolved == null || !Files.isRegularFile(resolved)) {
                    return MixOutcome.fail("Không tìm thấy file video cho cảnh: " + url);
                }
                scenePaths.add(resolved);
            }
        } catch (IOException ex) {
            return MixOutcome.fail("Không tải được video từ URL: " + ex.getMessage());
        }

        Path mediaDir = getUploadRoot().resolve("media").normalize();
        try {
            Files.createDirectories(mediaDir);
        } catch (IOException ex) {
            return MixOutcome.fail("Cannot create media directory: " + ex.getMessage());
        }

        String safeStem = sanitizeStem(storyboardUuid, "storyboard");
        String rand = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String finalName = "final_" + safeStem + "_" + rand + ".mp4";
        Path finalPath = mediaDir.resolve(finalName);
        Path concatRawTmp = mediaDir.resolve(".tmp_concat_" + rand + ".mp4");
        Path concatListTmp = mediaDir.resolve(".tmp_concat_" + rand + ".txt");

        try {
            // Single scene fast path
            if (scenePaths.size() == 1) {
                if (musicUrl != null && !musicUrl.isBlank() && clampVolume(bgmVolume) >= MIN_ACTIVE_VOLUME) {
                    MixOutcome mixed = mixBackgroundMusic(
                            toPublicUploadUrl(scenePaths.get(0)),
                            musicUrl,
                            trackId,
                            bgmVolume,
                            "final_" + safeStem
                    );
                    return mixed;
                }
                Files.copy(scenePaths.get(0), finalPath, StandardCopyOption.REPLACE_EXISTING);
                return MixOutcome.ok("/uploads/media/" + finalName);
            }

            List<VideoStreamInfo> infos = new ArrayList<>();
            for (Path scenePath : scenePaths) {
                VideoStreamInfo info = inspectVideo(scenePath);
                infos.add(info);
                totalSceneDuration += info.durationSeconds() > 0 ? info.durationSeconds() : DEFAULT_DURATION_SECONDS;
                if (totalSceneDuration > maxTotalDurationSeconds) {
                    return MixOutcome.fail("Tổng thời lượng video vượt quá giới hạn " + (long) maxTotalDurationSeconds + " giây");
                }
            }

            boolean canFastCopyConcat = areUniformStreams(infos) && runFastConcat(scenePaths, concatListTmp, concatRawTmp);
            if (!canFastCopyConcat) {
                deleteQuietly(concatRawTmp);
                boolean normalizedOk = runNormalizedConcat(scenePaths, infos, concatRawTmp);
                if (!normalizedOk || !Files.isRegularFile(concatRawTmp) || Files.size(concatRawTmp) < 1024) {
                    return MixOutcome.fail("Không thể ghép các cảnh video lại với nhau");
                }
            }

            double clampedVol = clampVolume(bgmVolume);
            if (musicUrl != null && !musicUrl.isBlank() && clampedVol >= MIN_ACTIVE_VOLUME) {
                MixOutcome mixed = mixBackgroundMusic(
                        "/uploads/media/" + concatRawTmp.getFileName().toString(),
                        musicUrl,
                        trackId,
                        clampedVol,
                        "final_" + safeStem
                );
                if (!mixed.success()) {
                    return mixed;
                }
                Path mixedFile = resolveLocalUploadPath(mixed.outputUrl());
                if (mixedFile != null && Files.isRegularFile(mixedFile)) {
                    Files.move(mixedFile, finalPath, StandardCopyOption.REPLACE_EXISTING);
                    return MixOutcome.ok("/uploads/media/" + finalName);
                }
                return mixed;
            }

            Files.move(concatRawTmp, finalPath, StandardCopyOption.REPLACE_EXISTING);
            return MixOutcome.ok("/uploads/media/" + finalName);
        } catch (Exception ex) {
            log.warn("Failed exporting concatenated storyboard {}: {}", storyboardUuid, ex.getMessage());
            return MixOutcome.fail("Lỗi xuất video hoàn chỉnh: " + ex.getMessage());
        } finally {
            deleteQuietly(concatRawTmp);
            deleteQuietly(concatListTmp);
        }
    }

    /**
     * Ensures a remote Free To Use / public MP3 track is cached under uploads/music/
     * or resolves an already local /uploads/... audio file safely.
     */
    Path ensureMusicCached(String musicUrl, String trackId) throws IOException {
        Path localMusic = resolveLocalUploadPath(musicUrl);
        if (localMusic != null && Files.isRegularFile(localMusic)) {
            return localMusic;
        }

        URI uri = URI.create(musicUrl.trim());
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"https".equals(scheme) && !"http".equals(scheme)) {
            throw new IllegalArgumentException("Unsupported music URL scheme");
        }
        if (!isSafePublicHost(uri.getHost())) {
            throw new IllegalArgumentException("Unsafe music URL host");
        }

        Path musicDir = getUploadRoot().resolve("music").normalize();
        Files.createDirectories(musicDir);

        String cacheKey = buildMusicCacheKey(trackId, musicUrl);
        Path targetPath = musicDir.resolve(cacheKey + ".mp3");
        if (Files.isRegularFile(targetPath) && Files.size(targetPath) > 1024) {
            return targetPath;
        }

        ResponseEntity<byte[]> response = restTemplate.getForEntity(uri, byte[].class);
        byte[] bytes = response.getBody();
        if (!response.getStatusCode().is2xxSuccessful() || bytes == null || bytes.length < 512) {
            throw new IOException("Empty or unsuccessful music download");
        }

        Path tmpFile = musicDir.resolve(".tmp_" + cacheKey + "_" + UUID.randomUUID().toString().substring(0, 6) + ".mp3");
        try {
            Files.write(tmpFile, bytes);
            Files.move(tmpFile, targetPath, StandardCopyOption.REPLACE_EXISTING);
            return targetPath;
        } finally {
            deleteQuietly(tmpFile);
        }
    }

    /**
     * Resolves a local /uploads/... or /api/uploads/... URL (or uploads/... path) safely inside uploadDir.
     */
    public Path resolveLocalUploadPath(String urlOrPath) {
        if (urlOrPath == null || urlOrPath.isBlank()) {
            return null;
        }
        String trimmed = urlOrPath.trim();
        String relative = null;

        int uploadsIdx = trimmed.indexOf("/uploads/");
        if (uploadsIdx >= 0) {
            relative = trimmed.substring(uploadsIdx + "/uploads/".length());
        } else if (trimmed.startsWith("uploads/")) {
            relative = trimmed.substring("uploads/".length());
        } else {
            return null;
        }

        int queryIdx = relative.indexOf('?');
        if (queryIdx >= 0) {
            relative = relative.substring(0, queryIdx);
        }
        if (relative.isBlank()) {
            return null;
        }

        Path root = getUploadRoot();
        Path resolved = root.resolve(relative).normalize();
        if (!resolved.startsWith(root)) {
            return null;
        }
        return resolved;
    }

    private String toPublicUploadUrl(Path localFile) {
        Path root = getUploadRoot();
        Path rel = root.relativize(localFile.toAbsolutePath().normalize());
        return "/uploads/" + rel.toString().replace('\\', '/');
    }

    private Path getUploadRoot() {
        return Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    private boolean runFastConcat(List<Path> scenePaths, Path concatListTmp, Path concatRawTmp)
            throws IOException, InterruptedException {
        StringBuilder sb = new StringBuilder();
        for (Path p : scenePaths) {
            String escaped = p.toAbsolutePath().normalize().toString()
                    .replace('\\', '/')
                    .replace("'", "'\\''");
            sb.append("file '").append(escaped).append("'\n");
        }
        Files.writeString(concatListTmp, sb.toString(), StandardCharsets.UTF_8);

        List<String> cmd = List.of(
                resolveFfmpegBinary(),
                "-y",
                "-hide_banner",
                "-loglevel", "error",
                "-f", "concat",
                "-safe", "0",
                "-i", concatListTmp.toString(),
                "-c", "copy",
                "-movflags", "+faststart",
                concatRawTmp.toString()
        );
        CommandResult res = runCommand(cmd, timeoutSeconds);
        return res.exitCode() == 0 && Files.isRegularFile(concatRawTmp) && Files.size(concatRawTmp) > 1024;
    }

    private boolean runNormalizedConcat(List<Path> scenePaths, List<VideoStreamInfo> infos, Path concatRawTmp)
            throws IOException, InterruptedException {
        VideoStreamInfo first = infos.get(0);
        int targetW = ensureEven(first.width() > 0 ? first.width() : 720);
        int targetH = ensureEven(first.height() > 0 ? first.height() : 1280);

        List<String> cmd = new ArrayList<>();
        cmd.add(resolveFfmpegBinary());
        cmd.add("-y");
        cmd.add("-hide_banner");
        cmd.add("-loglevel");
        cmd.add("error");

        for (Path p : scenePaths) {
            cmd.add("-i");
            cmd.add(p.toString());
        }

        // Append silent lavfi audio input for any scene that lacks an audio stream
        Map<Integer, Integer> silentAudioInputIdx = new HashMap<>();
        int nextInputIdx = scenePaths.size();
        for (int i = 0; i < infos.size(); i++) {
            if (!infos.get(i).hasAudio()) {
                double dur = infos.get(i).durationSeconds() > 0.2 ? infos.get(i).durationSeconds() : DEFAULT_DURATION_SECONDS;
                cmd.add("-f");
                cmd.add("lavfi");
                cmd.add("-t");
                cmd.add(String.format(Locale.US, "%.2f", dur));
                cmd.add("-i");
                cmd.add("anullsrc=channel_layout=stereo:sample_rate=44100");
                silentAudioInputIdx.put(i, nextInputIdx++);
            }
        }

        StringBuilder filter = new StringBuilder();
        StringBuilder concatInputs = new StringBuilder();
        for (int i = 0; i < infos.size(); i++) {
            filter.append(String.format(
                    Locale.US,
                    "[%d:v]scale=%d:%d:force_original_aspect_ratio=decrease,pad=%d:%d:(ow-iw)/2:(oh-ih)/2:black,setsar=1,fps=30,format=yuv420p[v%d];",
                    i, targetW, targetH, targetW, targetH, i
            ));
            Integer silentIdx = silentAudioInputIdx.get(i);
            if (silentIdx != null) {
                filter.append(String.format(
                        Locale.US,
                        "[%d:a]aformat=sample_rates=44100:channel_layouts=stereo[a%d];",
                        silentIdx, i
                ));
            } else {
                filter.append(String.format(
                        Locale.US,
                        "[%d:a]aformat=sample_rates=44100:channel_layouts=stereo[a%d];",
                        i, i
                ));
            }
            concatInputs.append("[v").append(i).append("][a").append(i).append("]");
        }
        filter.append(concatInputs)
                .append("concat=n=").append(infos.size()).append(":v=1:a=1[vout][aout]");

        cmd.add("-filter_complex");
        cmd.add(filter.toString());
        cmd.add("-map");
        cmd.add("[vout]");
        cmd.add("-map");
        cmd.add("[aout]");
        cmd.add("-c:v");
        cmd.add("libx264");
        cmd.add("-preset");
        cmd.add("veryfast");
        cmd.add("-crf");
        cmd.add("22");
        cmd.add("-pix_fmt");
        cmd.add("yuv420p");
        cmd.add("-c:a");
        cmd.add("aac");
        cmd.add("-b:a");
        cmd.add("192k");
        cmd.add("-movflags");
        cmd.add("+faststart");
        cmd.add(concatRawTmp.toString());

        CommandResult res = runCommand(cmd, timeoutSeconds);
        if (res.exitCode() != 0) {
            log.warn("FFmpeg normalized concat failed (exit={}): {}", res.exitCode(), res.output());
            return false;
        }
        return true;
    }

    private boolean areUniformStreams(List<VideoStreamInfo> infos) {
        if (infos.isEmpty()) return false;
        VideoStreamInfo first = infos.get(0);
        if (first.width() <= 0 || first.height() <= 0) return false;
        for (VideoStreamInfo info : infos) {
            if (info.width() != first.width()
                    || info.height() != first.height()
                    || info.hasAudio() != first.hasAudio()) {
                return false;
            }
        }
        return true;
    }

    private VideoStreamInfo inspectVideo(Path videoPath) {
        String ffprobe = resolveFfprobeBinary();
        int width = 0;
        int height = 0;
        boolean hasAudio = false;
        double duration = DEFAULT_DURATION_SECONDS;

        try {
            CommandResult videoRes = runCommand(
                    List.of(ffprobe, "-v", "error", "-select_streams", "v:0",
                            "-show_entries", "stream=width,height", "-of", "csv=p=0:s=x", videoPath.toString()),
                    15
            );
            if (videoRes.exitCode() == 0 && !videoRes.output().isBlank()) {
                String[] dims = videoRes.output().trim().split("\\R")[0].split("x");
                if (dims.length == 2) {
                    width = parsePositiveInt(dims[0], 0);
                    height = parsePositiveInt(dims[1], 0);
                }
            }
        } catch (Exception ignored) {
        }

        try {
            CommandResult audioRes = runCommand(
                    List.of(ffprobe, "-v", "error", "-select_streams", "a",
                            "-show_entries", "stream=codec_type", "-of", "csv=p=0", videoPath.toString()),
                    15
            );
            hasAudio = audioRes.exitCode() == 0 && !audioRes.output().isBlank();
        } catch (Exception ignored) {
        }

        try {
            CommandResult durRes = runCommand(
                    List.of(ffprobe, "-v", "error", "-show_entries", "format=duration",
                            "-of", "csv=p=0", videoPath.toString()),
                    15
            );
            if (durRes.exitCode() == 0 && !durRes.output().isBlank()) {
                duration = Double.parseDouble(durRes.output().trim().split("\\R")[0]);
            }
        } catch (Exception ignored) {
        }

        return new VideoStreamInfo(width, height, hasAudio, duration);
    }

    private boolean probeBinary(String binary) {
        if (binary == null || binary.isBlank()) {
            return false;
        }
        try {
            CommandResult res = runCommand(List.of(binary, "-version"), 10);
            return res.exitCode() == 0;
        } catch (Exception ex) {
            return false;
        }
    }

    String resolveFfmpegBinary() {
        if (cachedFfmpegBinary == null) {
            cachedFfmpegBinary = resolveBinary(configuredFfmpegPath, "ffmpeg");
        }
        return cachedFfmpegBinary;
    }

    String resolveFfprobeBinary() {
        if (cachedFfprobeBinary == null) {
            cachedFfprobeBinary = resolveBinary(configuredFfprobePath, "ffprobe");
        }
        return cachedFfprobeBinary;
    }

    private String resolveBinary(String configured, String toolName) {
        if (configured != null && !configured.isBlank() && !configured.equals(toolName)) {
            return configured.trim();
        }
        if (probeBinaryDirect(toolName)) {
            return toolName;
        }
        boolean isWindows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        if (isWindows) {
            String exeName = toolName + ".exe";
            List<Path> fixedCandidates = new ArrayList<>();
            String localAppData = System.getenv("LOCALAPPDATA");
            String userProfile = System.getenv("USERPROFILE");
            if (localAppData != null) {
                fixedCandidates.add(Paths.get(localAppData, "Microsoft", "WinGet", "Links", exeName));
            }
            fixedCandidates.add(Paths.get("C:", "ffmpeg", "bin", exeName));
            fixedCandidates.add(Paths.get("C:", "ProgramData", "chocolatey", "bin", exeName));
            if (userProfile != null) {
                fixedCandidates.add(Paths.get(userProfile, "scoop", "shims", exeName));
            }
            for (Path candidate : fixedCandidates) {
                if (Files.isRegularFile(candidate)) {
                    return candidate.toAbsolutePath().toString();
                }
            }
            if (localAppData != null) {
                Path wingetPackages = Paths.get(localAppData, "Microsoft", "WinGet", "Packages");
                if (Files.isDirectory(wingetPackages)) {
                    try (Stream<Path> walk = Files.find(wingetPackages, 4,
                            (path, attrs) -> attrs.isRegularFile()
                                    && path.getFileName().toString().equalsIgnoreCase(exeName))) {
                        Optional<Path> found = walk.findFirst();
                        if (found.isPresent()) {
                            return found.get().toAbsolutePath().toString();
                        }
                    } catch (IOException ignored) {
                    }
                }
            }
        }
        return (configured != null && !configured.isBlank()) ? configured.trim() : toolName;
    }

    private boolean probeBinaryDirect(String cmd) {
        try {
            CommandResult res = runCommand(List.of(cmd, "-version"), 5);
            return res.exitCode() == 0;
        } catch (Exception ex) {
            return false;
        }
    }

    private CommandResult runCommand(List<String> command, long timeoutSec) throws IOException, InterruptedException {
        boolean acquired = commandSlots.tryAcquire(Math.max(1L, timeoutSec), TimeUnit.SECONDS);
        if (!acquired) {
            return new CommandResult(-1, "FFmpeg command capacity is busy");
        }
        try {
            return commandRunner.run(command, timeoutSec);
        } finally {
            commandSlots.release();
        }
    }

    private static CommandResult executeOsCommand(List<String> command, long timeoutSec)
            throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);
        Process process = pb.start();
        TailOutputStream buffer = new TailOutputStream(DEFAULT_MAX_COMMAND_OUTPUT_BYTES);
        Thread reader = new Thread(() -> {
            try (InputStream is = process.getInputStream()) {
                byte[] chunk = new byte[8192];
                int read;
                while ((read = is.read(chunk)) >= 0) {
                    buffer.write(chunk, 0, read);
                }
            } catch (IOException ignored) {
            }
        });
        reader.setDaemon(true);
        reader.start();

        boolean finished = process.waitFor(timeoutSec, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            reader.join(2000);
            return new CommandResult(-1, "Command timed out after " + timeoutSec + "s\n" + buffer);
        }
        reader.join(2000);
        return new CommandResult(process.exitValue(), buffer.toString());
    }

    static final class TailOutputStream extends java.io.OutputStream {
        private final int maxBytes;
        private final java.io.ByteArrayOutputStream data;
        private long droppedBytes;

        TailOutputStream(int maxBytes) {
            this.maxBytes = maxBytes;
            this.data = new java.io.ByteArrayOutputStream(maxBytes);
        }

        @Override
        public synchronized void write(int b) {
            if (data.size() < maxBytes) data.write(b);
            else { data.write(b); trim(); }
        }

        @Override
        public synchronized void write(byte[] bytes, int off, int len) {
            if (len <= 0) return;
            data.write(bytes, off, len);
            trim();
        }

        private void trim() {
            byte[] current = data.toByteArray();
            if (current.length > maxBytes) {
                int keep = Math.max(0, maxBytes - 32);
                data.reset();
                data.write(current, current.length - keep, keep);
                droppedBytes += current.length - keep;
            }
        }

        @Override
        public synchronized String toString() {
            String prefix = droppedBytes > 0 ? "[output truncated; tail follows]\\n" : "";
            return prefix + data.toString(StandardCharsets.UTF_8);
        }
    }

    private static double clampVolume(double vol) {
        if (Double.isNaN(vol) || Double.isInfinite(vol)) {
            return 0.20;
        }
        return Math.max(0.0, Math.min(1.0, vol));
    }

    private static int ensureEven(int value) {
        int v = Math.max(64, value);
        return (v % 2 == 0) ? v : (v - 1);
    }

    private static int parsePositiveInt(String raw, int fallback) {
        try {
            int val = Integer.parseInt(raw.trim());
            return val > 0 ? val : fallback;
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static String sanitizeStem(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String cleaned = raw.replaceAll("[^a-zA-Z0-9_-]", "_").replaceAll("_+", "_");
        if (cleaned.length() > 36) {
            cleaned = cleaned.substring(0, 36);
        }
        return cleaned.isBlank() ? fallback : cleaned;
    }

    private static String buildMusicCacheKey(String trackId, String musicUrl) {
        String prefix = sanitizeStem(trackId, "track");
        String hash = sha256Hex(musicUrl).substring(0, 10);
        return prefix + "_" + hash;
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception ex) {
            return Integer.toHexString(input.hashCode());
        }
    }

    public VideoStreamInfo probeMediaUrl(String mediaUrlOrPath) throws IOException {
        if (!ffmpegEnabled || !isAvailable()) {
            return new VideoStreamInfo(0, 0, true, DEFAULT_DURATION_SECONDS);
        }
        Path path = resolveOrCacheInputMedia(mediaUrlOrPath);
        if (path == null || !Files.isRegularFile(path)) {
            throw new IllegalArgumentException("Không tìm thấy tệp media nguồn: " + mediaUrlOrPath);
        }
        return inspectVideo(path);
    }

    public Path extractAudioWavForStt(String mediaUrlOrPath) throws IOException, InterruptedException {
        if (!ffmpegEnabled || !isAvailable()) {
            throw new IllegalStateException("FFmpeg chưa sẵn sàng trên máy chủ.");
        }
        Path src = resolveOrCacheInputMedia(mediaUrlOrPath);
        if (src == null || !Files.isRegularFile(src)) {
            throw new IllegalArgumentException("Không tìm thấy tệp media nguồn.");
        }
        VideoStreamInfo info = inspectVideo(src);
        if (!info.hasAudio()) {
            throw new IllegalArgumentException("Video nguồn không có track âm thanh để nhận dạng giọng nói.");
        }
        Path mediaDir = getUploadRoot().resolve("media").normalize();
        Files.createDirectories(mediaDir);
        Path wavOut = mediaDir.resolve(".stt_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10) + ".wav");
        List<String> cmd = List.of(
                resolveFfmpegBinary(),
                "-y", "-hide_banner", "-loglevel", "error",
                "-i", src.toString(),
                "-vn", "-ac", "1", "-ar", "16000", "-c:a", "pcm_s16le",
                wavOut.toString()
        );
        CommandResult res = runCommand(cmd, timeoutSeconds);
        if (res.exitCode() != 0 || !Files.isRegularFile(wavOut) || Files.size(wavOut) < 256) {
            deleteQuietly(wavOut);
            throw new IllegalStateException("Tách âm thanh STT thất bại: " + truncate(res.output(), 200));
        }
        return wavOut;
    }

    public MixOutcome renderDubbedVideo(DubRenderSpec spec) {
        if (!ffmpegEnabled || !isAvailable()) {
            return MixOutcome.fail("FFmpeg chưa sẵn sàng trên máy chủ");
        }
        if (spec == null || spec.mediaUrl() == null || spec.mediaUrl().isBlank()) {
            return MixOutcome.fail("Thiếu URL video/audio nguồn");
        }

        Path mediaDir = getUploadRoot().resolve("media").normalize();
        try {
            Files.createDirectories(mediaDir);
        } catch (IOException ex) {
            return MixOutcome.fail("Không tạo được thư mục media: " + ex.getMessage());
        }

        String safeStem = sanitizeStem(spec.outputStem(), "dub");
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String outName = "dub_" + safeStem + "_" + suffix + ".mp4";
        Path targetPath = mediaDir.resolve(outName);
        Path tmpOut = mediaDir.resolve(".tmp_" + outName);
        Path tmpAss = null;

        try {
            Path srcMedia = resolveOrCacheInputMedia(spec.mediaUrl());
            if (srcMedia == null || !Files.isRegularFile(srcMedia)) {
                return MixOutcome.fail("Không tải/đọc được tệp media nguồn");
            }
            VideoStreamInfo info = inspectVideo(srcMedia);
            boolean hasVideoTrack = info.width() > 0 && info.height() > 0;
            double duration = info.durationSeconds() > 0.2 ? info.durationSeconds() : DEFAULT_DURATION_SECONDS;

            int[] dims = resolveDubTargetDimensions(info, spec.aspectRatio(), spec.resolution());
            int targetW = dims[0];
            int targetH = dims[1];

            List<DubAudioSegment> segments = spec.segments() != null ? spec.segments() : List.of();
            if (segments.size() > maxInputs) {
                return MixOutcome.fail("Quá nhiều đoạn thoại (tối đa " + maxInputs + ")");
            }
            double segmentDuration = segments.stream()
                    .filter(Objects::nonNull)
                    .mapToDouble(s -> Math.max(0.3, s.endSec() - s.startSec()))
                    .sum();
            if (segmentDuration > maxTotalDurationSeconds) {
                return MixOutcome.fail("Tổng thời lượng đoạn thoại vượt quá giới hạn " + (long) maxTotalDurationSeconds + " giây");
            }
            String mode = spec.mode() != null ? spec.mode().trim().toUpperCase(Locale.ROOT) : "DUB";
            boolean isSubOnly = "SUBTITLE_ONLY".equals(mode);

            List<Path> voicePaths = new ArrayList<>();
            List<DubAudioSegment> validSegments = new ArrayList<>();
            if (!isSubOnly) {
                for (DubAudioSegment seg : segments) {
                    if (seg == null || seg.audioUrl() == null || seg.audioUrl().isBlank()) {
                        continue;
                    }
                    List<Path> resolvedList = collectLocalAudioPaths(List.of(seg.audioUrl()));
                    if (!resolvedList.isEmpty()) {
                        voicePaths.add(resolvedList.get(0));
                        validSegments.add(seg);
                    }
                }
            }

            Path musicPath = (spec.musicUrl() != null && !spec.musicUrl().isBlank() && clampVolume(spec.bgmVolume()) >= MIN_ACTIVE_VOLUME)
                    ? ensureMusicCached(spec.musicUrl(), spec.trackId())
                    : null;

            List<String> cmd = new ArrayList<>();
            cmd.add(resolveFfmpegBinary());
            cmd.add("-y");
            cmd.add("-hide_banner");
            cmd.add("-loglevel");
            cmd.add("error");

            int mediaIdx = 0;
            if (hasVideoTrack) {
                cmd.add("-i");
                cmd.add(srcMedia.toString());
            } else {
                // Audio-only source: generate dark video backdrop + keep audio from input #1
                cmd.add("-f");
                cmd.add("lavfi");
                cmd.add("-i");
                cmd.add(String.format(Locale.US, "color=c=0x101419:s=%dx%d:r=30:d=%.2f", targetW, targetH, duration));
                cmd.add("-i");
                cmd.add(srcMedia.toString());
                mediaIdx = 1;
            }

            int nextIdx = mediaIdx + 1;
            List<Integer> voiceInputIndices = new ArrayList<>(voicePaths.size());
            for (Path vp : voicePaths) {
                cmd.add("-i");
                cmd.add(vp.toString());
                voiceInputIndices.add(nextIdx++);
            }

            int musicInputIdx = -1;
            if (musicPath != null) {
                cmd.add("-stream_loop");
                cmd.add("-1");
                cmd.add("-i");
                cmd.add(musicPath.toString());
                musicInputIdx = nextIdx++;
            }

            boolean needsVideoReencode = !hasVideoTrack
                    || spec.burnSubtitles()
                    || (spec.aspectRatio() != null && !"original".equalsIgnoreCase(spec.aspectRatio()))
                    || (spec.resolution() != null && !"original".equalsIgnoreCase(spec.resolution()));

            StringBuilder fc = new StringBuilder();
            if (needsVideoReencode) {
                fc.append(String.format(Locale.US,
                        "[0:v:0]scale=%d:%d:force_original_aspect_ratio=increase,crop=%d:%d,setsar=1,format=yuv420p",
                        targetW, targetH, targetW, targetH));
                if (spec.burnSubtitles() && !segments.isEmpty()) {
                    tmpAss = mediaDir.resolve(".tmp_sub_" + suffix + ".ass");
                    Files.writeString(tmpAss, buildDubAssSubtitle(spec, segments, targetW, targetH), StandardCharsets.UTF_8);
                    String assEscaped = tmpAss.toAbsolutePath().normalize().toString()
                            .replace("\\", "/")
                            .replace(":", "\\:")
                            .replace("'", "\\'");
                    fc.append(",ass='").append(assEscaped).append("'");
                }
                fc.append("[vout]");
            }

            List<String> audioLabels = new ArrayList<>();
            if (info.hasAudio() && !spec.muteOriginalAudio()) {
                double origVol = Math.max(0.0, Math.min(1.5, spec.originalVolume()));
                if (origVol >= MIN_ACTIVE_VOLUME) {
                    if (fc.length() > 0) fc.append(";");
                    fc.append("[").append(mediaIdx).append(":a]");
                    if (spec.removeVocals()) {
                        fc.append("aformat=channel_layouts=stereo,stereotools=mlev=0.015625,");
                    }
                    fc.append(String.format(Locale.US, "volume=%.2f[orig_a]", origVol));
                    audioLabels.add("[orig_a]");
                }
            }

            double vVol = Math.max(0.0, Math.min(1.5, spec.voiceVolume() > 0 ? spec.voiceVolume() : 1.0));
            for (int i = 0; i < voicePaths.size(); i++) {
                DubAudioSegment seg = validSegments.get(i);
                int inIdx = voiceInputIndices.get(i);
                String label = "[vseg" + i + "]";
                if (fc.length() > 0) fc.append(";");
                fc.append("[").append(inIdx).append(":a]aresample=44100,aformat=sample_fmts=fltp:channel_layouts=stereo");

                if ("DUB".equals(mode) && seg.endSec() > seg.startSec()) {
                    double segActualDur = inspectVideo(voicePaths.get(i)).durationSeconds();
                    double slotDur = Math.max(0.25, seg.endSec() - seg.startSec());
                    if (segActualDur > slotDur * 1.04) {
                        double tempo = Math.min(4.0, segActualDur / slotDur);
                        appendAtempoFilters(fc, tempo);
                    }
                }
                long delayMs = Math.max(0L, Math.round(seg.startSec() * 1000.0));
                if (delayMs > 0) {
                    fc.append(",adelay=").append(delayMs).append("|").append(delayMs);
                }
                fc.append(String.format(Locale.US, ",volume=%.2f%s", vVol, label));
                audioLabels.add(label);
            }

            if (musicInputIdx >= 0) {
                double bVol = clampVolume(spec.bgmVolume());
                if (fc.length() > 0) fc.append(";");
                fc.append(String.format(Locale.US, "[%d:a]aresample=44100,volume=%.3f[bgm_a]", musicInputIdx, bVol));
                audioLabels.add("[bgm_a]");
            }

            String audioMap = null;
            if (audioLabels.size() == 1) {
                audioMap = audioLabels.get(0);
            } else if (audioLabels.size() > 1) {
                if (fc.length() > 0) fc.append(";");
                for (String lbl : audioLabels) {
                    fc.append(lbl);
                }
                fc.append("amix=inputs=").append(audioLabels.size())
                        .append(":duration=first:dropout_transition=0:normalize=0[aout]");
                audioMap = "[aout]";
            }

            if (fc.length() > 0) {
                cmd.add("-filter_complex");
                cmd.add(fc.toString());
            }

            cmd.add("-map");
            cmd.add(needsVideoReencode ? "[vout]" : "0:v:0");

            if (audioMap != null) {
                cmd.add("-map");
                cmd.add(audioMap);
                cmd.add("-c:a");
                cmd.add("aac");
                cmd.add("-b:a");
                cmd.add("192k");
            } else {
                cmd.add("-an");
            }

            if (needsVideoReencode) {
                cmd.add("-c:v");
                cmd.add("libx264");
                cmd.add("-preset");
                cmd.add("veryfast");
                cmd.add("-crf");
                cmd.add("21");
            } else {
                cmd.add("-c:v");
                cmd.add("copy");
            }
            cmd.add("-t");
            cmd.add(String.format(Locale.US, "%.2f", duration));
            cmd.add("-movflags");
            cmd.add("+faststart");
            cmd.add(tmpOut.toString());

            CommandResult res = runCommand(cmd, Math.max(timeoutSeconds, 180L));
            if (res.exitCode() != 0 || !Files.isRegularFile(tmpOut) || Files.size(tmpOut) < 1024) {
                return MixOutcome.fail("FFmpeg xuất video lồng tiếng thất bại: " + truncate(res.output(), 220));
            }
            Files.move(tmpOut, targetPath, StandardCopyOption.REPLACE_EXISTING);
            return MixOutcome.ok("/uploads/media/" + outName);
        } catch (Exception ex) {
            log.warn("Dub video render failed: {}", ex.getMessage());
            return MixOutcome.fail("Lỗi xử lý FFmpeg lồng tiếng: " + ex.getMessage());
        } finally {
            deleteQuietly(tmpOut);
            deleteQuietly(tmpAss);
        }
    }

    private Path resolveOrCacheInputMedia(String mediaUrl) throws IOException {
        Path local = resolveLocalUploadPath(mediaUrl);
        if (local != null && Files.isRegularFile(local)) {
            return local;
        }
        String lower = mediaUrl.toLowerCase(Locale.ROOT);
        if (lower.matches(".*\\.(mp3|wav|m4a|ogg|aac|flac)(\\?.*)?$")) {
            return resolveOrCacheRemoteAudio(mediaUrl);
        }
        return resolveOrCacheRemoteVideo(mediaUrl);
    }

    private static int[] resolveDubTargetDimensions(VideoStreamInfo info, String aspectRatio, String resolution) {
        int srcW = info.width() > 0 ? info.width() : 1280;
        int srcH = info.height() > 0 ? info.height() : 720;
        int baseShort = "1080p".equalsIgnoreCase(resolution) ? 1080
                : "720p".equalsIgnoreCase(resolution) ? 720
                : Math.min(srcW, srcH);

        if ("9:16".equals(aspectRatio)) {
            return new int[]{ensureEven(baseShort), ensureEven((int) Math.round(baseShort * 16.0 / 9.0))};
        }
        if ("16:9".equals(aspectRatio)) {
            return new int[]{ensureEven((int) Math.round(baseShort * 16.0 / 9.0)), ensureEven(baseShort)};
        }
        if ("1:1".equals(aspectRatio)) {
            return new int[]{ensureEven(baseShort), ensureEven(baseShort)};
        }
        if ("720p".equalsIgnoreCase(resolution) || "1080p".equalsIgnoreCase(resolution)) {
            double scale = (double) baseShort / Math.max(1, Math.min(srcW, srcH));
            return new int[]{ensureEven((int) Math.round(srcW * scale)), ensureEven((int) Math.round(srcH * scale))};
        }
        return new int[]{ensureEven(srcW), ensureEven(srcH)};
    }

    private static void appendAtempoFilters(StringBuilder fc, double factor) {
        double remaining = factor;
        while (remaining > 2.0) {
            fc.append(",atempo=2.0");
            remaining /= 2.0;
        }
        if (remaining > 1.01) {
            fc.append(String.format(Locale.US, ",atempo=%.3f", remaining));
        }
    }

    private static String buildDubAssSubtitle(DubRenderSpec spec, List<DubAudioSegment> segments, int w, int h) {
        String font = (spec.fontName() != null && !spec.fontName().isBlank()) ? spec.fontName().trim() : "Arial";
        double scalePct = Math.max(60, Math.min(180, spec.fontSizePct() > 0 ? spec.fontSizePct() : 100));
        int fontSize = Math.max(18, (int) Math.round(h * 0.044 * (scalePct / 100.0)));
        String primaryAss = hexToAssColor(spec.karaokeHighlight() ? spec.highlightColorHex() : spec.textColorHex(), "&H00FFFFFF");
        String secondaryAss = hexToAssColor(spec.textColorHex(), "&H00FFFFFF");
        String outlineAss = hexToAssColor(spec.outlineColorHex(), "&H00000000");
        int borderStyle = spec.roundedBox() ? 3 : 1;
        int outline = Math.max(0, Math.min(10, spec.outlineThickness() > 0 ? spec.outlineThickness() / 8 : 2));
        int posPct = Math.max(5, Math.min(96, spec.positionPct() > 0 ? spec.positionPct() : 84));
        int marginV = Math.max(16, (int) Math.round((100 - posPct) / 100.0 * h * 0.85));

        StringBuilder sb = new StringBuilder();
        sb.append("[Script Info]\nScriptType: v4.00+\nPlayResX: ").append(w).append("\nPlayResY: ").append(h).append("\nWrapStyle: 2\n\n");
        sb.append("[V4+ Styles]\n");
        sb.append("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n");
        sb.append(String.format(Locale.US,
                "Style: Default,%s,%d,%s,%s,%s,&H80000000,1,0,0,0,100,100,0,0,%d,%d,0,2,24,24,%d,1\n\n",
                font, fontSize, primaryAss, secondaryAss, outlineAss, borderStyle, outline, marginV));
        sb.append("[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n");

        for (DubAudioSegment seg : segments) {
            if (seg == null || seg.text() == null || seg.text().isBlank()) continue;
            String rawText = spec.uppercase() ? seg.text().trim().toUpperCase(Locale.ROOT) : seg.text().trim();
            String safeText = rawText.replace("\r", "").replace("\n", "\\N").replace("{", "").replace("}", "");
            if (spec.karaokeHighlight()) {
                String[] words = safeText.split("\\s+");
                long totalCs = Math.max(10L, Math.round((seg.endSec() - seg.startSec()) * 100.0));
                long perWordCs = Math.max(5L, totalCs / Math.max(1, words.length));
                StringBuilder kText = new StringBuilder();
                for (int i = 0; i < words.length; i++) {
                    if (i > 0) kText.append(' ');
                    kText.append("{\\kf").append(perWordCs).append('}').append(words[i]);
                }
                safeText = kText.toString();
            }
            sb.append("Dialogue: 0,")
                    .append(formatAssTime(seg.startSec())).append(',')
                    .append(formatAssTime(Math.max(seg.startSec() + 0.2, seg.endSec())))
                    .append(",Default,,0,0,0,,").append(safeText).append('\n');
        }
        return sb.toString();
    }

    private static String hexToAssColor(String hex, String fallback) {
        if (hex == null || hex.isBlank()) return fallback;
        String clean = hex.trim().replace("#", "");
        if (clean.length() != 6) return fallback;
        try {
            String r = clean.substring(0, 2);
            String g = clean.substring(2, 4);
            String b = clean.substring(4, 6);
            return ("&H00" + b + g + r).toUpperCase(Locale.ROOT);
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static String formatAssTime(double totalSeconds) {
        long csTotal = Math.max(0L, Math.round(totalSeconds * 100.0));
        long h = csTotal / 360_000L;
        long m = (csTotal % 360_000L) / 6000L;
        long s = (csTotal % 6000L) / 100L;
        long cs = csTotal % 100L;
        return String.format(Locale.US, "%d:%02d:%02d.%02d", h, m, s, cs);
    }

    /**
     * Generates a valid silent PCM 16-bit mono WAV file under uploads/media/ for timed-caption timing.
     */
    public String writeSilentWav(double durationSeconds, String stem) {
        double safeDur = Math.max(0.5, Math.min(600.0, durationSeconds));
        int sampleRate = 16000;
        int numSamples = (int) Math.round(safeDur * sampleRate);
        int dataSize = numSamples * 2;
        int fileSize = 36 + dataSize;

        Path mediaDir = getUploadRoot().resolve("media").normalize();
        try {
            Files.createDirectories(mediaDir);
            String safeStem = sanitizeStem(stem, "voice");
            String fileName = "timed_" + safeStem + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8) + ".wav";
            Path target = mediaDir.resolve(fileName);

            byte[] wav = new byte[44 + dataSize];
            writeAscii(wav, 0, "RIFF");
            writeIntLe(wav, 4, fileSize);
            writeAscii(wav, 8, "WAVE");
            writeAscii(wav, 12, "fmt ");
            writeIntLe(wav, 16, 16);
            writeShortLe(wav, 20, (short) 1); // PCM
            writeShortLe(wav, 22, (short) 1); // Mono
            writeIntLe(wav, 24, sampleRate);
            writeIntLe(wav, 28, sampleRate * 2);
            writeShortLe(wav, 32, (short) 2);
            writeShortLe(wav, 34, (short) 16);
            writeAscii(wav, 36, "data");
            writeIntLe(wav, 40, dataSize);

            Files.write(target, wav);
            return "/uploads/media/" + fileName;
        } catch (IOException ex) {
            throw new RuntimeException("Không thể tạo file âm thanh tạm: " + ex.getMessage(), ex);
        }
    }

    /**
     * Server-side FFmpeg fallback renderer for 9:16 1080x1920 short videos (/thread, /faceless).
     * Composites optional background video (or dark #101820 canvas), optional BGM, and optional burned SRT subtitles.
     */
    public MixOutcome renderShortVideo(
            String backgroundVideoUrl,
            List<String> audioUrls,
            String musicUrl,
            String trackId,
            double voiceVolume,
            double bgmVolume,
            String srtContent,
            double durationSeconds,
            String outputStem
    ) {
        if (!ffmpegEnabled || !isAvailable()) {
            return MixOutcome.fail("FFmpeg chưa sẵn sàng trên máy chủ");
        }
        if (audioUrls != null && audioUrls.size() > maxInputs) {
            return MixOutcome.fail("Quá nhiều đoạn âm thanh (tối đa " + maxInputs + ")");
        }
        double safeDuration = Math.max(2.0, Math.min(600.0, durationSeconds > 0 ? durationSeconds : 8.0));
        Path mediaDir = getUploadRoot().resolve("media").normalize();
        try {
            Files.createDirectories(mediaDir);
        } catch (IOException ex) {
            return MixOutcome.fail("Cannot create media directory: " + ex.getMessage());
        }

        String safeStem = sanitizeStem(outputStem, "short");
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String outName = "short_" + safeStem + "_" + suffix + ".mp4";
        Path targetPath = mediaDir.resolve(outName);
        Path tmpOut = mediaDir.resolve(".tmp_" + outName);
        Path tmpSrt = null;
        Path tmpConcatAudioList = null;
        Path tmpVoiceConcat = null;

        try {
            Path bgPath = resolveOrCacheRemoteVideo(backgroundVideoUrl);
            Path musicPath = (musicUrl != null && !musicUrl.isBlank() && clampVolume(bgmVolume) >= MIN_ACTIVE_VOLUME)
                    ? ensureMusicCached(musicUrl, trackId)
                    : null;

            List<Path> voicePaths = collectLocalAudioPaths(audioUrls);
            if (voicePaths.size() == 1) {
                tmpVoiceConcat = voicePaths.get(0);
            } else if (voicePaths.size() > 1) {
                tmpConcatAudioList = mediaDir.resolve(".tmp_alist_" + suffix + ".txt");
                Path builtVoice = mediaDir.resolve(".tmp_vconcat_" + suffix + ".m4a");
                if (concatLocalAudioPaths(voicePaths, tmpConcatAudioList, builtVoice)) {
                    tmpVoiceConcat = builtVoice;
                }
            }

            List<String> cmd = new ArrayList<>();
            cmd.add(resolveFfmpegBinary());
            cmd.add("-y");
            cmd.add("-hide_banner");
            cmd.add("-loglevel");
            cmd.add("error");

            if (bgPath != null && Files.isRegularFile(bgPath)) {
                cmd.add("-stream_loop");
                cmd.add("-1");
                cmd.add("-i");
                cmd.add(bgPath.toString());
            } else {
                cmd.add("-f");
                cmd.add("lavfi");
                cmd.add("-i");
                cmd.add(String.format(Locale.US, "color=c=0x101820:s=1080x1920:r=30:d=%.2f", safeDuration));
            }

            int voiceInputIdx = -1;
            int musicInputIdx = -1;
            int nextIdx = 1;
            if (tmpVoiceConcat != null) {
                cmd.add("-i");
                cmd.add(tmpVoiceConcat.toString());
                voiceInputIdx = nextIdx++;
            }
            if (musicPath != null) {
                cmd.add("-stream_loop");
                cmd.add("-1");
                cmd.add("-i");
                cmd.add(musicPath.toString());
                musicInputIdx = nextIdx++;
            }

            StringBuilder vFilter = new StringBuilder("[0:v:0]scale=1080:1920:force_original_aspect_ratio=increase,crop=1080:1920,setsar=1,format=yuv420p");
            if (srtContent != null && !srtContent.isBlank()) {
                tmpSrt = mediaDir.resolve(".tmp_sub_" + suffix + ".srt");
                Files.writeString(tmpSrt, srtContent, StandardCharsets.UTF_8);
                String srtPathEscaped = tmpSrt.toAbsolutePath().normalize().toString()
                        .replace("\\", "/")
                        .replace(":", "\\:")
                        .replace("'", "\\'");
                vFilter.append(",subtitles='").append(srtPathEscaped)
                        .append("':force_style='FontName=Arial,FontSize=15,PrimaryColour=&H00FFFFFF,OutlineColour=&H00000000,BorderStyle=1,Outline=2,Alignment=10,MarginV=120'");
            }
            vFilter.append("[vout]");

            StringBuilder filterComplex = new StringBuilder(vFilter);
            String audioMap;
            if (voiceInputIdx >= 0 && musicInputIdx >= 0) {
                double vv = Math.max(0.0, Math.min(2.0, voiceVolume));
                double bv = clampVolume(bgmVolume);
                filterComplex.append(String.format(Locale.US,
                        ";[%d:a]volume=%.2f[vtrack];[%d:a]volume=%.3f[mtrack];[vtrack][mtrack]amix=inputs=2:duration=first:dropout_transition=2:normalize=0[aout]",
                        voiceInputIdx, vv, musicInputIdx, bv));
                audioMap = "[aout]";
            } else if (voiceInputIdx >= 0) {
                double vv = Math.max(0.0, Math.min(2.0, voiceVolume));
                filterComplex.append(String.format(Locale.US, ";[%d:a]volume=%.2f[aout]", voiceInputIdx, vv));
                audioMap = "[aout]";
            } else if (musicInputIdx >= 0) {
                double bv = clampVolume(bgmVolume);
                filterComplex.append(String.format(Locale.US, ";[%d:a]volume=%.3f[aout]", musicInputIdx, bv));
                audioMap = "[aout]";
            } else {
                audioMap = null;
            }

            cmd.add("-filter_complex");
            cmd.add(filterComplex.toString());
            cmd.add("-map");
            cmd.add("[vout]");
            if (audioMap != null) {
                cmd.add("-map");
                cmd.add(audioMap);
                cmd.add("-c:a");
                cmd.add("aac");
                cmd.add("-b:a");
                cmd.add("192k");
            } else {
                cmd.add("-an");
            }
            cmd.add("-c:v");
            cmd.add("libx264");
            cmd.add("-preset");
            cmd.add("veryfast");
            cmd.add("-crf");
            cmd.add("21");
            cmd.add("-t");
            cmd.add(String.format(Locale.US, "%.2f", safeDuration));
            cmd.add("-movflags");
            cmd.add("+faststart");
            cmd.add(tmpOut.toString());

            CommandResult res = runCommand(cmd, timeoutSeconds);
            if (res.exitCode() != 0 || !Files.isRegularFile(tmpOut) || Files.size(tmpOut) < 1024) {
                return MixOutcome.fail("FFmpeg render thất bại: " + truncate(res.output(), 220));
            }
            Files.move(tmpOut, targetPath, StandardCopyOption.REPLACE_EXISTING);
            return MixOutcome.ok("/uploads/media/" + outName);
        } catch (Exception ex) {
            log.warn("Short video render failed: {}", ex.getMessage());
            return MixOutcome.fail("Lỗi xuất video FFmpeg: " + ex.getMessage());
        } finally {
            deleteQuietly(tmpOut);
            deleteQuietly(tmpSrt);
            deleteQuietly(tmpConcatAudioList);
            if (tmpVoiceConcat != null && tmpVoiceConcat.getFileName().toString().startsWith(".tmp_vconcat_")) {
                deleteQuietly(tmpVoiceConcat);
            }
        }
    }

    /**
     * Merges ordered dialogue speech segments into a single MP3 under uploads/media/,
     * inserting an optional pause between speakers.
     */
    public MixOutcome mergeDialogueAudio(List<String> audioUrls, double pauseSeconds, String outputStem) {
        if (!ffmpegEnabled || !isAvailable()) {
            return MixOutcome.fail("FFmpeg chưa sẵn sàng trên máy chủ");
        }
        if (audioUrls != null && audioUrls.size() > maxInputs) {
            return MixOutcome.fail("Quá nhiều đoạn thoại (tối đa " + maxInputs + ")");
        }
        List<Path> paths = collectLocalAudioPaths(audioUrls);
        if (paths.isEmpty()) {
            return MixOutcome.fail("Chưa có đoạn thoại âm thanh hợp lệ để ghép");
        }

        Path mediaDir = getUploadRoot().resolve("media").normalize();
        try {
            Files.createDirectories(mediaDir);
        } catch (IOException ex) {
            return MixOutcome.fail("Không tạo được thư mục media: " + ex.getMessage());
        }

        String safeStem = sanitizeStem(outputStem, "dialogue");
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String outName = "dialogue_" + safeStem + "_" + suffix + ".mp3";
        Path targetPath = mediaDir.resolve(outName);
        Path tmpOut = mediaDir.resolve(".tmp_" + outName);
        double clampedPause = Math.max(0.0, Math.min(5.0, Double.isFinite(pauseSeconds) ? pauseSeconds : 0.35));

        try {
            List<String> cmd = new ArrayList<>();
            cmd.add(resolveFfmpegBinary());
            cmd.add("-y");
            cmd.add("-hide_banner");
            cmd.add("-loglevel");
            cmd.add("error");

            for (Path p : paths) {
                cmd.add("-i");
                cmd.add(p.toString());
            }

            if (paths.size() == 1) {
                cmd.add("-vn");
                cmd.add("-ar");
                cmd.add("44100");
                cmd.add("-ac");
                cmd.add("2");
                cmd.add("-c:a");
                cmd.add("libmp3lame");
                cmd.add("-q:a");
                cmd.add("2");
            } else {
                StringBuilder fc = new StringBuilder();
                StringBuilder inputs = new StringBuilder();
                for (int i = 0; i < paths.size(); i++) {
                    fc.append("[").append(i).append(":a]aresample=44100,aformat=sample_fmts=fltp:channel_layouts=stereo");
                    if (i < paths.size() - 1 && clampedPause > 0.04) {
                        fc.append(String.format(Locale.US, ",apad=pad_dur=%.2f", clampedPause));
                    }
                    fc.append("[a").append(i).append("];");
                    inputs.append("[a").append(i).append("]");
                }
                fc.append(inputs).append("concat=n=").append(paths.size()).append(":v=0:a=1[aout]");
                cmd.add("-filter_complex");
                cmd.add(fc.toString());
                cmd.add("-map");
                cmd.add("[aout]");
                cmd.add("-c:a");
                cmd.add("libmp3lame");
                cmd.add("-q:a");
                cmd.add("2");
            }
            cmd.add(tmpOut.toString());

            CommandResult res = runCommand(cmd, timeoutSeconds);
            if (res.exitCode() != 0 || !Files.isRegularFile(tmpOut) || Files.size(tmpOut) < 256) {
                return MixOutcome.fail("FFmpeg ghép hội thoại thất bại: " + truncate(res.output(), 220));
            }
            Files.move(tmpOut, targetPath, StandardCopyOption.REPLACE_EXISTING);
            return MixOutcome.ok("/uploads/media/" + outName);
        } catch (Exception ex) {
            log.warn("Dialogue audio merge failed: {}", ex.getMessage());
            return MixOutcome.fail("Lỗi ghép hội thoại FFmpeg: " + ex.getMessage());
        } finally {
            deleteQuietly(tmpOut);
        }
    }

    private List<Path> collectLocalAudioPaths(List<String> audioUrls) {
        if (audioUrls == null || audioUrls.isEmpty()) {
            return List.of();
        }
        List<Path> resolved = new ArrayList<>();
        for (String url : audioUrls) {
            if (url == null || url.isBlank()) {
                continue;
            }
            Path local = resolveLocalUploadPath(url);
            if (local != null && Files.isRegularFile(local)) {
                try {
                    if (Files.size(local) > 0) {
                        resolved.add(local);
                    }
                } catch (IOException ignored) {
                }
                continue;
            }
            try {
                Path cached = resolveOrCacheRemoteAudio(url);
                if (cached != null && Files.isRegularFile(cached)) {
                    resolved.add(cached);
                }
            } catch (Exception ex) {
                log.debug("Skipping remote audio '{}' during concat: {}", url, ex.getMessage());
            }
        }
        return resolved;
    }

    private boolean concatLocalAudioPaths(List<Path> voicePaths, Path concatListTmp, Path builtVoice)
            throws IOException, InterruptedException {
        if (voicePaths == null || voicePaths.isEmpty()) {
            return false;
        }
        List<String> cmd = new ArrayList<>();
        cmd.add(resolveFfmpegBinary());
        cmd.add("-y");
        cmd.add("-hide_banner");
        cmd.add("-loglevel");
        cmd.add("error");
        for (Path p : voicePaths) {
            cmd.add("-i");
            cmd.add(p.toString());
        }
        StringBuilder fc = new StringBuilder();
        StringBuilder inputs = new StringBuilder();
        for (int i = 0; i < voicePaths.size(); i++) {
            fc.append("[").append(i).append(":a]aresample=44100,aformat=sample_fmts=fltp:channel_layouts=stereo[a")
                    .append(i).append("];");
            inputs.append("[a").append(i).append("]");
        }
        fc.append(inputs).append("concat=n=").append(voicePaths.size()).append(":v=0:a=1[aout]");
        cmd.add("-filter_complex");
        cmd.add(fc.toString());
        cmd.add("-map");
        cmd.add("[aout]");
        cmd.add("-c:a");
        cmd.add("aac");
        cmd.add("-b:a");
        cmd.add("192k");
        cmd.add(builtVoice.toString());

        CommandResult res = runCommand(cmd, timeoutSeconds);
        return res.exitCode() == 0 && Files.isRegularFile(builtVoice) && Files.size(builtVoice) > 256;
    }

    private Path resolveOrCacheRemoteAudio(String audioUrl) throws IOException {
        if (audioUrl == null || audioUrl.isBlank()) {
            return null;
        }
        URI uri = URI.create(audioUrl.trim());
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"https".equals(scheme) || !isSafePublicHost(uri.getHost())) {
            throw new IllegalArgumentException("Audio URL không hợp lệ hoặc không an toàn");
        }
        Path audioDir = getUploadRoot().resolve("audio_cache").normalize();
        Files.createDirectories(audioDir);
        String key = sha256Hex(audioUrl).substring(0, 14);
        String lower = audioUrl.toLowerCase(Locale.ROOT);
        String ext = lower.contains(".wav") ? ".wav" : (lower.contains(".m4a") ? ".m4a" : ".mp3");
        Path target = audioDir.resolve(key + ext);
        if (Files.isRegularFile(target) && Files.size(target) > 256) {
            return target;
        }
        ResponseEntity<byte[]> resp = restTemplate.getForEntity(uri, byte[].class);
        byte[] bytes = resp.getBody();
        if (!resp.getStatusCode().is2xxSuccessful() || bytes == null || bytes.length < 256) {
            throw new IOException("Không tải được âm thanh từ URL");
        }
        Path tmp = audioDir.resolve(".tmp_" + key + ext);
        try {
            Files.write(tmp, bytes);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            return target;
        } finally {
            deleteQuietly(tmp);
        }
    }

    private Path resolveOrCacheRemoteVideo(String videoUrl) throws IOException {
        if (videoUrl == null || videoUrl.isBlank()) {
            return null;
        }
        Path local = resolveLocalUploadPath(videoUrl);
        if (local != null && Files.isRegularFile(local)) {
            return local;
        }
        URI uri = URI.create(videoUrl.trim());
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"https".equals(scheme) || !isSafePublicHost(uri.getHost())) {
            throw new IllegalArgumentException("Video URL không hợp lệ hoặc không an toàn");
        }
        Path bgDir = getUploadRoot().resolve("bg_cache").normalize();
        Files.createDirectories(bgDir);
        String key = sha256Hex(videoUrl).substring(0, 14);
        Path target = bgDir.resolve(key + ".mp4");
        if (Files.isRegularFile(target) && Files.size(target) > 1024) {
            return target;
        }
        ResponseEntity<byte[]> resp = restTemplate.getForEntity(uri, byte[].class);
        byte[] bytes = resp.getBody();
        if (!resp.getStatusCode().is2xxSuccessful() || bytes == null || bytes.length < 1024) {
            throw new IOException("Không tải được video nền từ URL");
        }
        Path tmp = bgDir.resolve(".tmp_" + key + ".mp4");
        try {
            Files.write(tmp, bytes);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            return target;
        } finally {
            deleteQuietly(tmp);
        }
    }

    private static void writeAscii(byte[] dst, int offset, String ascii) {
        byte[] b = ascii.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(b, 0, dst, offset, b.length);
    }

    private static void writeIntLe(byte[] dst, int offset, int v) {
        dst[offset] = (byte) (v & 0xff);
        dst[offset + 1] = (byte) ((v >>> 8) & 0xff);
        dst[offset + 2] = (byte) ((v >>> 16) & 0xff);
        dst[offset + 3] = (byte) ((v >>> 24) & 0xff);
    }

    private static void writeShortLe(byte[] dst, int offset, short v) {
        dst[offset] = (byte) (v & 0xff);
        dst[offset + 1] = (byte) ((v >>> 8) & 0xff);
    }

    public static boolean isSafePublicHost(String host) {
        if (host == null || host.isBlank()) {
            return false;
        }
        String lower = host.toLowerCase(Locale.ROOT);
        if (lower.equals("localhost") || lower.endsWith(".local") || lower.endsWith(".internal")) {
            return false;
        }
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            for (InetAddress addr : addresses) {
                if (addr.isAnyLocalAddress()
                        || addr.isLoopbackAddress()
                        || addr.isLinkLocalAddress()
                        || addr.isSiteLocalAddress()
                        || addr.isMulticastAddress()) {
                    return false;
                }
            }
            return addresses.length > 0;
        } catch (Exception ex) {
            return false;
        }
    }

    private static void deleteQuietly(Path path) {
        if (path != null) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException ignored) {
            }
        }
    }

    private static String truncate(String val, int max) {
        if (val == null) return "";
        String trimmed = val.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max - 3) + "...";
    }

    private static String truncateTail(String val, int max) {
        if (val == null) return "";
        String trimmed = val.trim();
        if (trimmed.length() <= max) return trimmed;
        return "..." + trimmed.substring(trimmed.length() - Math.max(1, max - 3));
    }

    /**
     * Trims and normalizes mixed image/video clips into target framing, concatenates seamlessly,
     * and applies optional voiceover segments, subtitles, and continuous background music.
     */
    public MixOutcome renderAiEditorTimeline(AiEditorTimelineSpec spec) {
        if (!ffmpegEnabled) {
            return MixOutcome.fail("FFmpeg is disabled in configuration");
        }
        if (spec == null || spec.clips() == null || spec.clips().isEmpty()) {
            return MixOutcome.fail("Chưa có phân cảnh nào trong timeline để dựng.");
        }
        if (spec.clips().size() > maxInputs) {
            return MixOutcome.fail("Quá nhiều phân cảnh (tối đa " + maxInputs + ")");
        }
        if (!isAvailable()) {
            return MixOutcome.fail("FFmpeg / FFprobe binary chưa sẵn sàng trên máy chủ");
        }

        int outW = 1280;
        int outH = 720;
        String ar = spec.targetAspectRatio() != null ? spec.targetAspectRatio().trim() : "16:9";
        switch (ar) {
            case "9:16" -> { outW = 720; outH = 1280; }
            case "1:1" -> { outW = 720; outH = 720; }
            case "4:5" -> { outW = 720; outH = 900; }
            default -> { outW = 1280; outH = 720; }
        }

        Path mediaDir = getUploadRoot().resolve("media").normalize();
        try {
            Files.createDirectories(mediaDir);
        } catch (IOException ex) {
            return MixOutcome.fail("Cannot create media directory: " + ex.getMessage());
        }

        String rand = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String safeStem = sanitizeStem(spec.outputStem(), "aieditor");
        List<Path> tempSegments = new ArrayList<>();
        List<DubAudioSegment> dubAudioSegments = new ArrayList<>();
        Path concatListTmp = mediaDir.resolve(".tmp_ai_list_" + rand + ".txt");
        Path assembledBaseTmp = mediaDir.resolve(".tmp_ai_base_" + safeStem + "_" + rand + ".mp4");

        try {
            String ffmpegBin = resolveFfmpegBinary();
            double cursorSec = 0.0;
            double totalDuration = 0.0;
            for (int i = 0; i < spec.clips().size(); i++) {
                AiEditorClipSpec clip = spec.clips().get(i);
                Path srcPath = resolveOrCacheInputMedia(clip.mediaUrl());
                if (srcPath == null || !Files.isRegularFile(srcPath)) {
                    return MixOutcome.fail("Không tìm thấy media cho cảnh #" + (i + 1) + ": " + clip.mediaUrl());
                }

                double clipDur = Math.max(1.0, clip.endSec() - clip.startSec());
                totalDuration += clipDur;
                if (totalDuration > maxTotalDurationSeconds) {
                    return MixOutcome.fail("Tổng thời lượng timeline vượt quá giới hạn " + (long) maxTotalDurationSeconds + " giây");
                }
                Path segPath = mediaDir.resolve(".tmp_ai_seg_" + rand + "_" + i + ".mp4");
                tempSegments.add(segPath);

                boolean hasSrcAudio = false;
                if (!clip.image()) {
                    try {
                        VideoStreamInfo info = inspectVideo(srcPath);
                        hasSrcAudio = info.hasAudio();
                    } catch (Exception ignored) {
                    }
                }

                List<String> cmd = new ArrayList<>();
                cmd.add(ffmpegBin);
                cmd.add("-y");
                if (clip.image()) {
                    cmd.add("-loop");
                    cmd.add("1");
                    cmd.add("-t");
                    cmd.add(String.format(Locale.US, "%.3f", clipDur));
                    cmd.add("-i");
                    cmd.add(srcPath.toAbsolutePath().toString());
                    cmd.add("-f");
                    cmd.add("lavfi");
                    cmd.add("-t");
                    cmd.add(String.format(Locale.US, "%.3f", clipDur));
                    cmd.add("-i");
                    cmd.add("anullsrc=channel_layout=stereo:sample_rate=48000");

                    int totalFrames = Math.max(30, (int) Math.round(clipDur * 30.0));
                    String vf = String.format(
                            Locale.US,
                            "scale=%d:%d:force_original_aspect_ratio=increase,crop=%d:%d,zoompan=z='min(zoom+0.001,1.08)':d=%d:s=%dx%d:fps=30,setsar=1,format=yuv420p",
                            outW * 2, outH * 2, outW * 2, outH * 2, totalFrames, outW, outH
                    );
                    cmd.add("-vf");
                    cmd.add(vf);
                    cmd.add("-map");
                    cmd.add("0:v:0");
                    cmd.add("-map");
                    cmd.add("1:a");
                } else {
                    cmd.add("-ss");
                    cmd.add(String.format(Locale.US, "%.3f", Math.max(0.0, clip.startSec())));
                    cmd.add("-t");
                    cmd.add(String.format(Locale.US, "%.3f", clipDur));
                    cmd.add("-i");
                    cmd.add(srcPath.toAbsolutePath().toString());
                    if (!hasSrcAudio || !spec.keepOriginalAudio()) {
                        cmd.add("-f");
                        cmd.add("lavfi");
                        cmd.add("-t");
                        cmd.add(String.format(Locale.US, "%.3f", clipDur));
                        cmd.add("-i");
                        cmd.add("anullsrc=channel_layout=stereo:sample_rate=48000");
                    }
                    String vf = String.format(
                            Locale.US,
                            "scale=%d:%d:force_original_aspect_ratio=increase,crop=%d:%d,setsar=1,fps=30,format=yuv420p",
                            outW, outH, outW, outH
                    );
                    cmd.add("-vf");
                    cmd.add(vf);
                    cmd.add("-map");
                    cmd.add("0:v:0");
                    cmd.add("-map");
                    cmd.add(hasSrcAudio && spec.keepOriginalAudio() ? "0:a:0" : "1:a");
                }

                cmd.add("-c:v");
                cmd.add("libx264");
                cmd.add("-preset");
                cmd.add("veryfast");
                cmd.add("-c:a");
                cmd.add("aac");
                cmd.add("-ar");
                cmd.add("48000");
                cmd.add("-ac");
                cmd.add("2");
                cmd.add("-shortest");
                cmd.add(segPath.toAbsolutePath().toString());

                CommandResult segRes = runCommand(cmd, Math.max(45L, timeoutSeconds));
                if (segRes.exitCode() != 0 || !Files.isRegularFile(segPath)) {
                    return MixOutcome.fail("Chuẩn hóa cảnh #" + (i + 1) + " thất bại: " + truncateTail(segRes.output(), 320));
                }

                String subText = clip.overlayText() != null ? clip.overlayText().trim() : "";
                if (clip.voiceoverAudioUrl() != null && !clip.voiceoverAudioUrl().isBlank()) {
                    dubAudioSegments.add(new DubAudioSegment(
                            clip.voiceoverAudioUrl(),
                            cursorSec,
                            cursorSec + clipDur,
                            subText
                    ));
                } else if (!subText.isBlank()) {
                    dubAudioSegments.add(new DubAudioSegment(
                            null,
                            cursorSec,
                            cursorSec + clipDur,
                            subText
                    ));
                }
                cursorSec += clipDur;
            }

            StringBuilder listSb = new StringBuilder();
            for (Path p : tempSegments) {
                String esc = p.toAbsolutePath().normalize().toString().replace("\\", "/").replace("'", "'\\''");
                listSb.append("file '").append(esc).append("'\n");
            }
            Files.writeString(concatListTmp, listSb.toString(), StandardCharsets.UTF_8);

            List<String> concatCmd = List.of(
                    ffmpegBin, "-y",
                    "-f", "concat", "-safe", "0",
                    "-i", concatListTmp.toAbsolutePath().toString(),
                    "-c", "copy",
                    "-movflags", "+faststart",
                    assembledBaseTmp.toAbsolutePath().toString()
            );
            CommandResult concatRes = runCommand(concatCmd, Math.max(60L, timeoutSeconds));
            if (concatRes.exitCode() != 0 || !Files.isRegularFile(assembledBaseTmp)) {
                return MixOutcome.fail("Ghép nối timeline thất bại: " + truncateTail(concatRes.output(), 320));
            }

            boolean hasVoice = dubAudioSegments.stream().anyMatch(s -> s.audioUrl() != null && !s.audioUrl().isBlank());
            boolean needsPostMix = hasVoice
                    || spec.burnSubtitles()
                    || (spec.musicUrl() != null && !spec.musicUrl().isBlank())
                    || (spec.trackId() != null && !spec.trackId().isBlank());

            if (!needsPostMix) {
                Path finalOut = mediaDir.resolve("aieditor_" + safeStem + "_" + rand + ".mp4");
                Files.move(assembledBaseTmp, finalOut);
                return MixOutcome.ok(toPublicUploadUrl(finalOut));
            }

            String baseUrl = toPublicUploadUrl(assembledBaseTmp);
            double origVol = spec.keepOriginalAudio() ? (hasVoice ? 0.35 : 1.0) : 0.0;
            return renderDubbedVideo(new DubRenderSpec(
                    baseUrl,
                    hasVoice ? "VOICEOVER" : "SUBTITLE_ONLY",
                    dubAudioSegments,
                    !spec.keepOriginalAudio(),
                    false,
                    origVol,
                    1.0,
                    spec.musicUrl(),
                    spec.trackId(),
                    spec.bgmVolume(),
                    spec.burnSubtitles(),
                    null,
                    null,
                    true,
                    "Montserrat",
                    5,
                    "#FFFFFF",
                    "#FDE047",
                    "#000000",
                    3,
                    false,
                    false,
                    84,
                    "aieditor_" + safeStem
            ));
        } catch (IOException ex) {
            return MixOutcome.fail("Lỗi I/O dựng video AI Editor: " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return MixOutcome.fail("Tiến trình dựng video bị gián đoạn");
        } finally {
            for (Path p : tempSegments) deleteQuietly(p);
            deleteQuietly(concatListTmp);
            deleteQuietly(assembledBaseTmp);
        }
    }

    /**
     * Strips existing container metadata from a video file, optionally removes H.264 unregistered user data SEI,
     * and applies optional user-supplied metadata tags cleanly without re-encoding video frames.
     */
    public MixOutcome cleanAndRewriteVideoMetadata(
            Path srcPath,
            Path dstPath,
            Map<String, String> metadataFields,
            boolean stripH264Sei
    ) {
        if (!ffmpegEnabled || !isAvailable()) {
            return MixOutcome.fail("FFmpeg / FFprobe binary chưa sẵn sàng trên máy chủ");
        }
        String ffmpegBin = resolveFfmpegBinary();
        List<String> baseCmd = new ArrayList<>();
        baseCmd.add(ffmpegBin);
        baseCmd.add("-y");
        baseCmd.add("-hide_banner");
        baseCmd.add("-i");
        baseCmd.add(srcPath.toAbsolutePath().toString());
        baseCmd.add("-map");
        baseCmd.add("0:v:0");
        baseCmd.add("-map");
        baseCmd.add("0:a?");
        baseCmd.add("-map_metadata");
        baseCmd.add("-1");
        baseCmd.add("-map_chapters");
        baseCmd.add("-1");
        if (metadataFields != null) {
            metadataFields.forEach((k, v) -> {
                if (k != null && !k.isBlank() && v != null && !v.isBlank()) {
                    baseCmd.add("-metadata");
                    baseCmd.add(k.trim() + "=" + v.trim());
                }
            });
        }
        baseCmd.add("-c");
        baseCmd.add("copy");
        baseCmd.add("-movflags");
        baseCmd.add("+faststart");

        try {
            if (stripH264Sei) {
                List<String> seiCmd = new ArrayList<>(baseCmd);
                seiCmd.add("-bsf:v");
                seiCmd.add("filter_units=remove_types=6");
                seiCmd.add(dstPath.toAbsolutePath().toString());
                CommandResult res = runCommand(seiCmd, Math.max(90L, timeoutSeconds));
                if (res.exitCode() == 0 && Files.isRegularFile(dstPath)) {
                    return MixOutcome.ok(dstPath.toAbsolutePath().toString());
                }
                deleteQuietly(dstPath);
            }

            List<String> plainCmd = new ArrayList<>(baseCmd);
            plainCmd.add(dstPath.toAbsolutePath().toString());
            CommandResult res = runCommand(plainCmd, Math.max(90L, timeoutSeconds));
            if (res.exitCode() != 0 || !Files.isRegularFile(dstPath)) {
                return MixOutcome.fail("Xoá metadata video thất bại: " + truncateTail(res.output(), 320));
            }
            return MixOutcome.ok(dstPath.toAbsolutePath().toString());
        } catch (IOException ex) {
            return MixOutcome.fail("Lỗi I/O xử lý metadata video: " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return MixOutcome.fail("Xử lý metadata video bị gián đoạn");
        }
    }

    /**
     * Upscales video via Lanczos resampling (up to 4K 3840x2160) and applies edge sharpening.
     */
    public MixOutcome enhanceVideoFile(Path srcPath, Path dstPath, int scaleFactor, String sharpness) {
        if (!ffmpegEnabled || !isAvailable()) {
            return MixOutcome.fail("FFmpeg / FFprobe binary chưa sẵn sàng trên máy chủ");
        }
        VideoStreamInfo info = inspectVideo(srcPath);
        if (info.durationSeconds() > 605.0) {
            return MixOutcome.fail("Video vượt quá thời lượng tối đa 10 phút (" + (int) info.durationSeconds() + "s).");
        }
        int factor = scaleFactor == 4 ? 4 : 2;
        int srcW = info.width() > 0 ? info.width() : 1280;
        int srcH = info.height() > 0 ? info.height() : 720;
        long rawW = (long) srcW * factor;
        long rawH = (long) srcH * factor;
        double capRatio = Math.min(1.0, Math.min(3840.0 / Math.max(1, rawW), 2160.0 / Math.max(1, rawH)));
        if (rawW < rawH) {
            capRatio = Math.min(1.0, Math.min(2160.0 / Math.max(1, rawW), 3840.0 / Math.max(1, rawH)));
        }
        int targetW = Math.max(2, ((int) Math.round(rawW * capRatio) / 2) * 2);
        int targetH = Math.max(2, ((int) Math.round(rawH * capRatio) / 2) * 2);

        double unsharpAmount = switch (sharpness != null ? sharpness.trim().toLowerCase(Locale.ROOT) : "medium") {
            case "light", "nhe" -> 0.45;
            case "strong", "dam" -> 1.30;
            default -> 0.85;
        };

        String vf = String.format(
                Locale.US,
                "scale=%d:%d:flags=lanczos,unsharp=5:5:%.2f:5:5:0.0,format=yuv420p",
                targetW, targetH, unsharpAmount
        );
        List<String> cmd = new ArrayList<>();
        cmd.add(resolveFfmpegBinary());
        cmd.add("-y");
        cmd.add("-hide_banner");
        cmd.add("-i");
        cmd.add(srcPath.toAbsolutePath().toString());
        cmd.add("-vf");
        cmd.add(vf);
        cmd.add("-map");
        cmd.add("0:v:0");
        cmd.add("-c:v");
        cmd.add("libx264");
        cmd.add("-preset");
        cmd.add("fast");
        cmd.add("-crf");
        cmd.add("18");
        if (info.hasAudio()) {
            cmd.add("-map");
            cmd.add("0:a:0");
            cmd.add("-c:a");
            cmd.add("copy");
        } else {
            cmd.add("-an");
        }
        cmd.add("-movflags");
        cmd.add("+faststart");
        cmd.add(dstPath.toAbsolutePath().toString());

        try {
            CommandResult res = runCommand(cmd, Math.max(240L, timeoutSeconds));
            if (res.exitCode() != 0 || !Files.isRegularFile(dstPath)) {
                return MixOutcome.fail("Nâng chất lượng video thất bại: " + truncateTail(res.output(), 320));
            }
            return MixOutcome.ok(dstPath.toAbsolutePath().toString());
        } catch (IOException ex) {
            return MixOutcome.fail("Lỗi I/O nâng chất lượng video: " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return MixOutcome.fail("Tiến trình nâng chất lượng bị gián đoạn");
        }
    }

    /**
     * Stitches multiple clips into a uniform MP4 matching aspect ratio with optional mute.
     */
    public MixOutcome stitchClipsToFile(
            List<String> clipUrls,
            String aspectRatio,
            boolean muteOriginal,
            String outputStem
    ) {
        if (!ffmpegEnabled) {
            return MixOutcome.fail("FFmpeg / FFprobe binary chưa sẵn sàng trên máy chủ");
        }
        if (clipUrls == null || clipUrls.size() < 2) {
            return MixOutcome.fail("Cần ít nhất 2 clip để ghép video.");
        }
        if (clipUrls.size() > maxInputs) {
            return MixOutcome.fail("Quá nhiều clip (tối đa " + maxInputs + ")");
        }
        if (!isAvailable()) {
            return MixOutcome.fail("FFmpeg / FFprobe binary chưa sẵn sàng trên máy chủ");
        }

        int outW = 1280;
        int outH = 720;
        String ar = aspectRatio != null ? aspectRatio.trim() : "9:16";
        switch (ar) {
            case "9:16" -> { outW = 720; outH = 1280; }
            case "1:1" -> { outW = 720; outH = 720; }
            default -> { outW = 1280; outH = 720; }
        }

        Path mediaDir = getUploadRoot().resolve("media").normalize();
        try {
            Files.createDirectories(mediaDir);
        } catch (IOException ex) {
            return MixOutcome.fail("Cannot create media directory: " + ex.getMessage());
        }

        String rand = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String safeStem = sanitizeStem(outputStem, "stitch");
        List<Path> tempSegments = new ArrayList<>();
        double totalDuration = 0.0;
        Path concatListTmp = mediaDir.resolve(".tmp_stitch_list_" + rand + ".txt");
        Path finalOut = mediaDir.resolve("stitch_" + safeStem + "_" + rand + ".mp4");
        String ffmpegBin = resolveFfmpegBinary();

        try {
            for (int i = 0; i < clipUrls.size(); i++) {
                Path srcPath = resolveOrCacheInputMedia(clipUrls.get(i));
                if (srcPath == null || !Files.isRegularFile(srcPath)) {
                    return MixOutcome.fail("Không tìm thấy video cho clip #" + (i + 1));
                }
                VideoStreamInfo info = inspectVideo(srcPath);
                double clipDur = info.durationSeconds() > 0 ? info.durationSeconds() : DEFAULT_DURATION_SECONDS;
                totalDuration += clipDur;
                if (totalDuration > maxTotalDurationSeconds) {
                    return MixOutcome.fail("Tổng thời lượng video vượt quá giới hạn " + (long) maxTotalDurationSeconds + " giây");
                }
                boolean keepAudio = !muteOriginal && info.hasAudio();

                Path segPath = mediaDir.resolve(".tmp_stitch_seg_" + rand + "_" + i + ".mp4");
                tempSegments.add(segPath);

                List<String> cmd = new ArrayList<>();
                cmd.add(ffmpegBin);
                cmd.add("-y");
                cmd.add("-hide_banner");
                cmd.add("-i");
                cmd.add(srcPath.toAbsolutePath().toString());
                if (!keepAudio) {
                    cmd.add("-f");
                    cmd.add("lavfi");
                    cmd.add("-t");
                    cmd.add(String.format(Locale.US, "%.3f", clipDur));
                    cmd.add("-i");
                    cmd.add("anullsrc=channel_layout=stereo:sample_rate=48000");
                }
                String vf = String.format(
                        Locale.US,
                        "scale=%d:%d:force_original_aspect_ratio=increase,crop=%d:%d,setsar=1,fps=30,format=yuv420p",
                        outW, outH, outW, outH
                );
                cmd.add("-vf");
                cmd.add(vf);
                cmd.add("-map");
                cmd.add("0:v:0");
                cmd.add("-map");
                cmd.add(keepAudio ? "0:a:0" : "1:a");
                cmd.add("-c:v");
                cmd.add("libx264");
                cmd.add("-preset");
                cmd.add("veryfast");
                cmd.add("-video_track_timescale");
                cmd.add("90000");
                cmd.add("-c:a");
                cmd.add("aac");
                cmd.add("-ar");
                cmd.add("48000");
                cmd.add("-ac");
                cmd.add("2");
                cmd.add("-shortest");
                cmd.add(segPath.toAbsolutePath().toString());

                CommandResult res = runCommand(cmd, Math.max(60L, timeoutSeconds));
                if (res.exitCode() != 0 || !Files.isRegularFile(segPath)) {
                    return MixOutcome.fail("Chuẩn hóa clip #" + (i + 1) + " thất bại: " + truncateTail(res.output(), 320));
                }
            }

            StringBuilder sb = new StringBuilder();
            for (Path p : tempSegments) {
                String esc = p.toAbsolutePath().normalize().toString().replace("\\", "/").replace("'", "'\\''");
                sb.append("file '").append(esc).append("'\n");
            }
            Files.writeString(concatListTmp, sb.toString(), StandardCharsets.UTF_8);

            List<String> concatCmd = List.of(
                    ffmpegBin, "-y", "-hide_banner",
                    "-f", "concat", "-safe", "0",
                    "-i", concatListTmp.toAbsolutePath().toString(),
                    "-c", "copy",
                    "-movflags", "+faststart",
                    finalOut.toAbsolutePath().toString()
            );
            CommandResult concatRes = runCommand(concatCmd, Math.max(90L, timeoutSeconds));
            if (concatRes.exitCode() != 0 || !Files.isRegularFile(finalOut)) {
                return MixOutcome.fail("Ghép video thất bại: " + truncateTail(concatRes.output(), 320));
            }
            return MixOutcome.ok(toPublicUploadUrl(finalOut));
        } catch (IOException ex) {
            return MixOutcome.fail("Lỗi I/O ghép video: " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return MixOutcome.fail("Tiến trình ghép video bị gián đoạn");
        } finally {
            for (Path p : tempSegments) deleteQuietly(p);
            deleteQuietly(concatListTmp);
        }
    }

    public record SalesPostSpec(
            String ttsAudioUrl,
            String srtContent,
            boolean burnSubtitles,
            String logoUrl,
            String logoPosition,
            int logoWidthPct,
            String targetAspectRatio,
            String outputStem
    ) {}

    /**
     * Extracts the last frame of a completed video clip as a PNG under uploads/media/
     * for sequential frame-chaining in Step 5 QA -> next scene render.
     */
    public MixOutcome extractLastFrame(String videoUrl, String outputStem) {
        if (!ffmpegEnabled || !isAvailable()) {
            return MixOutcome.fail("FFmpeg chưa sẵn sàng trên máy chủ");
        }
        if (videoUrl == null || videoUrl.isBlank()) {
            return MixOutcome.fail("Thiếu URL video nguồn");
        }
        try {
            Path videoPath = resolveOrCacheInputMedia(videoUrl);
            if (videoPath == null || !Files.isRegularFile(videoPath)) {
                return MixOutcome.fail("Không tìm thấy file video nguồn");
            }
            Path mediaDir = getUploadRoot().resolve("media").normalize();
            Files.createDirectories(mediaDir);
            String safeStem = sanitizeStem(outputStem, "lastframe");
            String rand = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
            String outName = "lastframe_" + safeStem + "_" + rand + ".png";
            Path outPath = mediaDir.resolve(outName);
            Path tmpPath = mediaDir.resolve(".tmp_" + outName);

            try {
                List<String> cmd = List.of(
                        resolveFfmpegBinary(),
                        "-y",
                        "-hide_banner",
                        "-loglevel", "error",
                        "-sseof", "-0.15",
                        "-i", videoPath.toAbsolutePath().toString(),
                        "-update", "1",
                        "-frames:v", "1",
                        tmpPath.toAbsolutePath().toString()
                );
                CommandResult res = runCommand(cmd, Math.max(30L, timeoutSeconds));
                if (res.exitCode() != 0 || !Files.isRegularFile(tmpPath) || Files.size(tmpPath) < 256) {
                    return MixOutcome.fail("Không trích xuất được frame cuối: " + truncate(res.output(), 200));
                }
                Files.move(tmpPath, outPath, StandardCopyOption.REPLACE_EXISTING);
                return MixOutcome.ok(toPublicUploadUrl(outPath));
            } finally {
                deleteQuietly(tmpPath);
            }
        } catch (Exception ex) {
            log.warn("Failed to extract last frame for {}: {}", videoUrl, ex.getMessage());
            return MixOutcome.fail("Lỗi trích xuất frame cuối: " + ex.getMessage());
        }
    }

    /**
     * Applies optional TTS narration audio, PNG logo overlay, SRT subtitle burn-in,
     * and target aspect ratio normalization onto an exported sales MP4.
     */
    public MixOutcome applySalesPostProcess(String baseVideoUrl, SalesPostSpec spec) {
        if (spec == null || baseVideoUrl == null || baseVideoUrl.isBlank()) {
            return MixOutcome.ok(baseVideoUrl);
        }
        boolean hasTts = spec.ttsAudioUrl() != null && !spec.ttsAudioUrl().isBlank();
        boolean hasSrt = spec.burnSubtitles() && spec.srtContent() != null && !spec.srtContent().isBlank();
        boolean hasLogo = spec.logoUrl() != null && !spec.logoUrl().isBlank();
        boolean hasAspect = spec.targetAspectRatio() != null && !spec.targetAspectRatio().isBlank();

        if (!hasTts && !hasSrt && !hasLogo && !hasAspect) {
            return MixOutcome.ok(baseVideoUrl);
        }
        if (!ffmpegEnabled || !isAvailable()) {
            return MixOutcome.fail("FFmpeg chưa sẵn sàng trên máy chủ");
        }

        Path mediaDir = getUploadRoot().resolve("media").normalize();
        Path tmpOut = null;
        Path tmpSrt = null;
        try {
            Files.createDirectories(mediaDir);
            Path videoPath = resolveOrCacheInputMedia(baseVideoUrl);
            if (videoPath == null || !Files.isRegularFile(videoPath)) {
                return MixOutcome.fail("Không tìm thấy video nguồn để hậu kỳ");
            }
            VideoStreamInfo info = inspectVideo(videoPath);

            Path ttsPath = hasTts ? resolveOrCacheInputMedia(spec.ttsAudioUrl()) : null;
            Path logoPath = hasLogo ? resolveOrCacheInputMedia(spec.logoUrl()) : null;

            boolean needAspectReencode = false;
            int outW = info.width() > 0 ? ensureEven(info.width()) : 720;
            int outH = info.height() > 0 ? ensureEven(info.height()) : 1280;
            if (hasAspect) {
                String ar = spec.targetAspectRatio().trim();
                int wantW = switch (ar) {
                    case "16:9" -> 1280;
                    case "1:1" -> 720;
                    default -> 720;
                };
                int wantH = switch (ar) {
                    case "16:9" -> 720;
                    case "1:1" -> 720;
                    default -> 1280;
                };
                if (Math.abs((double) outW / Math.max(1, outH) - (double) wantW / wantH) > 0.06) {
                    outW = wantW;
                    outH = wantH;
                    needAspectReencode = true;
                }
            }

            boolean actualLogo = logoPath != null && Files.isRegularFile(logoPath);
            boolean actualTts = ttsPath != null && Files.isRegularFile(ttsPath);
            if (!actualTts && !hasSrt && !actualLogo && !needAspectReencode) {
                return MixOutcome.ok(baseVideoUrl);
            }

            String safeStem = sanitizeStem(spec.outputStem(), "sales_post");
            String rand = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
            String outName = "post_" + safeStem + "_" + rand + ".mp4";
            Path outPath = mediaDir.resolve(outName);
            tmpOut = mediaDir.resolve(".tmp_" + outName);

            List<String> cmd = new ArrayList<>();
            cmd.add(resolveFfmpegBinary());
            cmd.add("-y");
            cmd.add("-hide_banner");
            cmd.add("-loglevel");
            cmd.add("error");
            cmd.add("-i");
            cmd.add(videoPath.toAbsolutePath().toString());

            int nextIdx = 1;
            int logoIdx = -1;
            int ttsIdx = -1;
            if (actualLogo) {
                cmd.add("-i");
                cmd.add(logoPath.toAbsolutePath().toString());
                logoIdx = nextIdx++;
            }
            if (actualTts) {
                cmd.add("-i");
                cmd.add(ttsPath.toAbsolutePath().toString());
                ttsIdx = nextIdx++;
            }

            boolean modifyVideo = needAspectReencode || actualLogo || hasSrt;
            StringBuilder filter = new StringBuilder();
            String vLabel = "0:v:0";

            if (modifyVideo) {
                filter.append("[0:v:0]");
                if (needAspectReencode) {
                    filter.append(String.format(
                            Locale.US,
                            "scale=%d:%d:force_original_aspect_ratio=increase,crop=%d:%d,setsar=1,",
                            outW, outH, outW, outH
                    ));
                }
                filter.append("format=yuv420p[vbase]");
                vLabel = "[vbase]";

                if (actualLogo) {
                    int widthPct = Math.max(8, Math.min(40, spec.logoWidthPct() > 0 ? spec.logoWidthPct() : 16));
                    int logoPx = Math.max(48, Math.round(outW * (widthPct / 100.0f)));
                    String pos = spec.logoPosition() != null ? spec.logoPosition().trim().toLowerCase(Locale.ROOT) : "bottom-right";
                    String overlayXY = switch (pos) {
                        case "top-left" -> "x=24:y=24";
                        case "top-right" -> "x=W-w-24:y=24";
                        case "bottom-left" -> "x=24:y=H-h-24";
                        case "center" -> "x=(W-w)/2:y=(H-h)/2";
                        default -> "x=W-w-24:y=H-h-24";
                    };
                    filter.append(String.format(Locale.US, ";[%d:v]scale=%d:-1[logo_scaled];%s[logo_scaled]overlay=%s[vlogo]",
                            logoIdx, logoPx, vLabel, overlayXY));
                    vLabel = "[vlogo]";
                }

                if (hasSrt) {
                    tmpSrt = mediaDir.resolve(".tmp_sales_sub_" + rand + ".srt");
                    Files.writeString(tmpSrt, spec.srtContent(), StandardCharsets.UTF_8);
                    String srtPathEscaped = tmpSrt.toAbsolutePath().normalize().toString()
                            .replace("\\", "/")
                            .replace(":", "\\:")
                            .replace("'", "\\'");
                    filter.append(";").append(vLabel)
                            .append("subtitles='").append(srtPathEscaped)
                            .append("':force_style='FontName=Arial,FontSize=14,PrimaryColour=&H00FFFFFF,OutlineColour=&H00000000,BorderStyle=1,Outline=2,Alignment=2,MarginV=48'[vsub]");
                    vLabel = "[vsub]";
                }
            }

            String aLabel = null;
            if (actualTts) {
                if (filter.length() > 0) filter.append(";");
                if (info.hasAudio()) {
                    filter.append(String.format(
                            Locale.US,
                            "[0:a]volume=0.35[aorig];[%d:a]volume=1.15[atts];[aorig][atts]amix=inputs=2:duration=first:dropout_transition=2:normalize=0[aout]",
                            ttsIdx
                    ));
                } else {
                    filter.append(String.format(Locale.US, "[%d:a]volume=1.10[aout]", ttsIdx));
                }
                aLabel = "[aout]";
            }

            if (filter.length() > 0) {
                cmd.add("-filter_complex");
                cmd.add(filter.toString());
            }

            cmd.add("-map");
            cmd.add(vLabel);
            if (aLabel != null) {
                cmd.add("-map");
                cmd.add(aLabel);
            } else if (info.hasAudio()) {
                cmd.add("-map");
                cmd.add("0:a:0");
            }

            if (modifyVideo) {
                cmd.add("-c:v");
                cmd.add("libx264");
                cmd.add("-preset");
                cmd.add("veryfast");
                cmd.add("-crf");
                cmd.add("20");
            } else {
                cmd.add("-c:v");
                cmd.add("copy");
            }

            if (aLabel != null) {
                cmd.add("-c:a");
                cmd.add("aac");
                cmd.add("-b:a");
                cmd.add("192k");
            } else if (info.hasAudio()) {
                cmd.add("-c:a");
                cmd.add("copy");
            }

            cmd.add("-movflags");
            cmd.add("+faststart");
            cmd.add("-shortest");
            cmd.add(tmpOut.toAbsolutePath().toString());

            CommandResult res = runCommand(cmd, Math.max(120L, timeoutSeconds));
            if (res.exitCode() != 0 || !Files.isRegularFile(tmpOut) || Files.size(tmpOut) < 1024) {
                return MixOutcome.fail("Hậu kỳ MP4 thất bại: " + truncate(res.output(), 240));
            }
            Files.move(tmpOut, outPath, StandardCopyOption.REPLACE_EXISTING);
            return MixOutcome.ok(toPublicUploadUrl(outPath));
        } catch (Exception ex) {
            log.warn("Failed sales post-process for {}: {}", baseVideoUrl, ex.getMessage());
            return MixOutcome.fail("Lỗi hậu kỳ MP4: " + ex.getMessage());
        } finally {
            deleteQuietly(tmpOut);
            deleteQuietly(tmpSrt);
        }
    }
}
