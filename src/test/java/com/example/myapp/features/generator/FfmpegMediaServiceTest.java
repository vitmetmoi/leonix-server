package com.example.myapp.features.generator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FfmpegMediaServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void boundsFfmpegDiagnosticTail() throws Exception {
        FfmpegMediaService.TailOutputStream tail = new FfmpegMediaService.TailOutputStream(64);
        tail.write("prefix that should be discarded ".getBytes());
        tail.write("important final diagnostic".repeat(10).getBytes());

        String output = tail.toString();
        assertTrue(output.length() <= 100);
        assertTrue(output.contains("important final diagnostic"));
        assertTrue(output.contains("output truncated"));
    }

    @Test
    void rejectsTooManyStitchInputsBeforeRunningFfmpeg() {
        FfmpegMediaService service = new FfmpegMediaService(
                new RestTemplate(), tempDir.toString(), true, "ffmpeg", "ffprobe", 60,
                2, 600.0, 2, (cmd, timeout) -> {
                    fail("FFmpeg must not run for an oversized input list");
                    return new FfmpegMediaService.CommandResult(0, "");
                }
        );

        FfmpegMediaService.MixOutcome result = service.stitchClipsToFile(
                List.of("/uploads/media/a.mp4", "/uploads/media/b.mp4", "/uploads/media/c.mp4"),
                "16:9", false, "too_many"
        );

        assertFalse(result.success());
        assertTrue(result.errorMessage().contains("tối đa 2"));
    }

    @Test
    void rejectsStitchWhenAggregateDurationExceedsConfiguredLimit() throws Exception {
        Path mediaDir = Files.createDirectories(tempDir.resolve("media"));
        Files.write(mediaDir.resolve("a.mp4"), new byte[2048]);
        Files.write(mediaDir.resolve("b.mp4"), new byte[2048]);
        FfmpegMediaService service = new FfmpegMediaService(
                new RestTemplate(), tempDir.toString(), true, "ffmpeg", "ffprobe", 60,
                32, 5.0, 2, (cmd, timeout) -> {
                    String joined = String.join(" ", cmd);
                    if (cmd.contains("-version")) return new FfmpegMediaService.CommandResult(0, "ok");
                    if (joined.contains("stream=width,height")) return new FfmpegMediaService.CommandResult(0, "1280x720");
                    if (joined.contains("stream=codec_type")) return new FfmpegMediaService.CommandResult(0, "audio");
                    if (joined.contains("format=duration")) return new FfmpegMediaService.CommandResult(0, "4.0");
                    Files.write(Path.of(cmd.get(cmd.size() - 1)), new byte[2048]);
                    return new FfmpegMediaService.CommandResult(0, "");
                }
        );

        FfmpegMediaService.MixOutcome result = service.stitchClipsToFile(
                List.of("/uploads/media/a.mp4", "/uploads/media/b.mp4"), "16:9", false, "too_long"
        );

        assertFalse(result.success());
        assertFalse(result.errorMessage().contains("600"));
        assertTrue(result.errorMessage().contains("5 giây"));
    }

    @Test
    void mixBackgroundMusic_usesNormalizeZeroWhenSourceVideoHasAudio() throws Exception {
        Path mediaDir = Files.createDirectories(tempDir.resolve("media"));
        Path musicDir = Files.createDirectories(tempDir.resolve("music"));
        Path sourceVideo = Files.write(mediaDir.resolve("raw_scene.mp4"), new byte[2048]);
        Path localBgm = Files.write(musicDir.resolve("bgm.mp3"), new byte[2048]);

        List<List<String>> recordedCommands = new ArrayList<>();
        FfmpegMediaService.CommandRunner runner = (cmd, timeout) -> {
            recordedCommands.add(cmd);
            String joined = String.join(" ", cmd);
            if (cmd.contains("-version")) {
                return new FfmpegMediaService.CommandResult(0, "ffmpeg version 9.1");
            }
            if (joined.contains("stream=width,height")) {
                return new FfmpegMediaService.CommandResult(0, "720x1280");
            }
            if (joined.contains("stream=codec_type")) {
                return new FfmpegMediaService.CommandResult(0, "audio\n");
            }
            if (joined.contains("format=duration")) {
                return new FfmpegMediaService.CommandResult(0, "10.0");
            }
            // Write fake output MP4 for the final ffmpeg argument
            Path outFile = Path.of(cmd.get(cmd.size() - 1));
            Files.write(outFile, new byte[4096]);
            return new FfmpegMediaService.CommandResult(0, "");
        };

        FfmpegMediaService service = new FfmpegMediaService(
                new RestTemplate(),
                tempDir.toString(),
                true,
                "ffmpeg",
                "ffprobe",
                60,
                runner
        );

        FfmpegMediaService.MixOutcome outcome = service.mixBackgroundMusic(
                "/uploads/media/" + sourceVideo.getFileName(),
                "/uploads/music/" + localBgm.getFileName(),
                "enlivening",
                0.22,
                "scene_1"
        );

        assertTrue(outcome.success());
        assertNotNull(outcome.outputUrl());
        assertTrue(outcome.outputUrl().startsWith("/uploads/media/mixed_scene_1_"));

        List<String> mixCmd = recordedCommands.stream()
                .filter(c -> c.contains("-filter_complex"))
                .findFirst()
                .orElseThrow();
        int filterIdx = mixCmd.indexOf("-filter_complex");
        String filter = mixCmd.get(filterIdx + 1);
        assertTrue(filter.contains("volume=0.220"));
        assertTrue(filter.contains("amix=inputs=2:duration=first:dropout_transition=2:normalize=0"));
        assertTrue(mixCmd.contains("-c:v") && mixCmd.contains("copy"));
    }

    @Test
    void mixBackgroundMusic_handlesSilentVideoWithoutAmix() throws Exception {
        Path mediaDir = Files.createDirectories(tempDir.resolve("media"));
        Path musicDir = Files.createDirectories(tempDir.resolve("music"));
        Files.write(mediaDir.resolve("silent.mp4"), new byte[2048]);
        Files.write(musicDir.resolve("bgm2.mp3"), new byte[2048]);

        List<List<String>> recordedCommands = new ArrayList<>();
        FfmpegMediaService.CommandRunner runner = (cmd, timeout) -> {
            recordedCommands.add(cmd);
            String joined = String.join(" ", cmd);
            if (cmd.contains("-version")) {
                return new FfmpegMediaService.CommandResult(0, "ffmpeg version 9.1");
            }
            if (joined.contains("stream=codec_type")) {
                return new FfmpegMediaService.CommandResult(0, "");
            }
            if (joined.contains("format=duration")) {
                return new FfmpegMediaService.CommandResult(0, "6.0");
            }
            if (cmd.contains("-filter_complex")) {
                Files.write(Path.of(cmd.get(cmd.size() - 1)), new byte[4096]);
            }
            return new FfmpegMediaService.CommandResult(0, "");
        };

        FfmpegMediaService service = new FfmpegMediaService(
                new RestTemplate(),
                tempDir.toString(),
                true,
                "ffmpeg",
                "ffprobe",
                60,
                runner
        );

        FfmpegMediaService.MixOutcome outcome = service.mixBackgroundMusic(
                "/uploads/media/silent.mp4",
                "/uploads/music/bgm2.mp3",
                "track2",
                0.35,
                "silent"
        );

        assertTrue(outcome.success());
        List<String> mixCmd = recordedCommands.stream()
                .filter(c -> c.contains("-filter_complex"))
                .findFirst()
                .orElseThrow();
        String filter = mixCmd.get(mixCmd.indexOf("-filter_complex") + 1);
        assertFalse(filter.contains("amix="));
        assertTrue(filter.contains("[1:a]volume=0.350"));
    }

    @Test
    void mixBackgroundMusic_rejectsLoopbackMusicUrl() throws Exception {
        Path mediaDir = Files.createDirectories(tempDir.resolve("media"));
        Files.write(mediaDir.resolve("raw.mp4"), new byte[2048]);

        FfmpegMediaService service = new FfmpegMediaService(
                new RestTemplate(),
                tempDir.toString(),
                true,
                "ffmpeg",
                "ffprobe",
                60,
                (cmd, timeout) -> new FfmpegMediaService.CommandResult(0, "ok")
        );

        FfmpegMediaService.MixOutcome outcome = service.mixBackgroundMusic(
                "/uploads/media/raw.mp4",
                "http://127.0.0.1:8080/internal.mp3",
                "bad",
                0.20,
                "raw"
        );

        assertFalse(outcome.success());
        assertNotNull(outcome.errorMessage());
    }

    @Test
    void exportConcatenatedVideo_fallsBackToNormalizedConcatWhenStreamsDiffer() throws Exception {
        Path mediaDir = Files.createDirectories(tempDir.resolve("media"));
        Path musicDir = Files.createDirectories(tempDir.resolve("music"));
        Files.write(mediaDir.resolve("s1.mp4"), new byte[2048]);
        Files.write(mediaDir.resolve("s2.mp4"), new byte[2048]);
        Files.write(musicDir.resolve("bgm3.mp3"), new byte[2048]);

        List<List<String>> recorded = new ArrayList<>();
        FfmpegMediaService.CommandRunner runner = (cmd, timeout) -> {
            recorded.add(cmd);
            String joined = String.join(" ", cmd);
            if (cmd.contains("-version")) {
                return new FfmpegMediaService.CommandResult(0, "ok");
            }
            if (joined.contains("stream=width,height")) {
                return new FfmpegMediaService.CommandResult(0, joined.contains("s1.mp4") ? "720x1280" : "1080x1920");
            }
            if (joined.contains("stream=codec_type")) {
                return new FfmpegMediaService.CommandResult(0, joined.contains("s1.mp4") ? "audio\n" : "");
            }
            if (joined.contains("format=duration")) {
                return new FfmpegMediaService.CommandResult(0, "8.0");
            }
            if (cmd.contains("-filter_complex")) {
                Files.write(Path.of(cmd.get(cmd.size() - 1)), new byte[4096]);
            }
            return new FfmpegMediaService.CommandResult(0, "");
        };

        FfmpegMediaService service = new FfmpegMediaService(
                new RestTemplate(),
                tempDir.toString(),
                true,
                "ffmpeg",
                "ffprobe",
                60,
                runner
        );

        FfmpegMediaService.MixOutcome outcome = service.exportConcatenatedVideo(
                List.of("/uploads/media/s1.mp4", "/uploads/media/s2.mp4"),
                "/uploads/music/bgm3.mp3",
                "t3",
                0.20,
                "sales_123"
        );

        assertTrue(outcome.success());
        assertNotNull(outcome.outputUrl());
        assertTrue(outcome.outputUrl().startsWith("/uploads/media/final_sales_123_"));
        assertTrue(recorded.stream().anyMatch(c -> String.join(" ", c).contains("anullsrc")));
    }

    @Test
    void cleanMetadataAndEnhanceVideo_buildExpectedFfmpegArgs() throws Exception {
        Path mediaDir = Files.createDirectories(tempDir.resolve("media"));
        Path src = Files.write(mediaDir.resolve("src_vid.mp4"), new byte[1024]);
        Path cleaned = tempDir.resolve("cleaned.mp4");
        Path enhanced = tempDir.resolve("enhanced.mp4");

        List<List<String>> recorded = new ArrayList<>();
        FfmpegMediaService.CommandRunner runner = (cmd, timeout) -> {
            recorded.add(cmd);
            String joined = String.join(" ", cmd);
            if (cmd.contains("-version")) return new FfmpegMediaService.CommandResult(0, "ffmpeg 7");
            if (joined.contains("stream=width,height")) return new FfmpegMediaService.CommandResult(0, "1920x1080");
            if (joined.contains("stream=codec_type")) return new FfmpegMediaService.CommandResult(0, "audio");
            if (joined.contains("format=duration")) return new FfmpegMediaService.CommandResult(0, "12.0");
            Files.write(Path.of(cmd.get(cmd.size() - 1)), new byte[2048]);
            return new FfmpegMediaService.CommandResult(0, "");
        };

        FfmpegMediaService service = new FfmpegMediaService(
                new RestTemplate(), tempDir.toString(), true, "ffmpeg", "ffprobe", 60, runner
        );

        FfmpegMediaService.MixOutcome metaOut = service.cleanAndRewriteVideoMetadata(
                src, cleaned, java.util.Map.of("title", "LeoNix", "artist", "Studio"), true
        );
        assertTrue(metaOut.success());
        assertTrue(recorded.stream().anyMatch(c ->
                String.join(" ", c).contains("-map_metadata -1")
                        && String.join(" ", c).contains("filter_units=remove_types=6")));

        recorded.clear();
        FfmpegMediaService.MixOutcome enhOut = service.enhanceVideoFile(src, enhanced, 4, "strong");
        assertTrue(enhOut.success());
        assertTrue(recorded.stream().anyMatch(c ->
                String.join(" ", c).contains("scale=3840:2160:flags=lanczos")
                        && String.join(" ", c).contains("unsharp=5:5:1.30")));
    }

    @Test
    void stitchClipsToFile_mapsPrimaryVideoStreamAndReportsErrorTail() throws Exception {
        Path mediaDir = Files.createDirectories(tempDir.resolve("media"));
        Files.write(mediaDir.resolve("clip1.mp4"), new byte[1024]);
        Files.write(mediaDir.resolve("clip2.mp4"), new byte[1024]);

        List<List<String>> recorded = new ArrayList<>();
        FfmpegMediaService.CommandRunner okRunner = (cmd, timeout) -> {
            recorded.add(cmd);
            String joined = String.join(" ", cmd);
            if (cmd.contains("-version")) return new FfmpegMediaService.CommandResult(0, "ffmpeg 9.1");
            if (joined.contains("stream=width,height")) return new FfmpegMediaService.CommandResult(0, "1280x720");
            if (joined.contains("stream=codec_type")) return new FfmpegMediaService.CommandResult(0, "audio");
            if (joined.contains("format=duration")) return new FfmpegMediaService.CommandResult(0, "5.0");
            Files.write(Path.of(cmd.get(cmd.size() - 1)), new byte[2048]);
            return new FfmpegMediaService.CommandResult(0, "");
        };

        FfmpegMediaService okService = new FfmpegMediaService(
                new RestTemplate(), tempDir.toString(), true, "ffmpeg", "ffprobe", 60, okRunner
        );
        FfmpegMediaService.MixOutcome okOut = okService.stitchClipsToFile(
                List.of("/uploads/media/clip1.mp4", "/uploads/media/clip2.mp4"),
                "16:9",
                true,
                "pair"
        );
        assertTrue(okOut.success());
        List<List<String>> segCmds = recorded.stream()
                .filter(c -> c.contains("-vf"))
                .toList();
        assertEquals(2, segCmds.size());
        for (List<String> c : segCmds) {
            assertTrue(c.contains("0:v:0"), "Expected -map 0:v:0 to exclude attached_pic thumbnails");
            assertFalse(c.contains("0:v"), "Should not use wildcard 0:v when attached_pic may exist");
            assertTrue(c.contains("-hide_banner"));
        }

        // Verify failure output preserves tail diagnostics instead of only the leading banner
        String longBanner = "ffmpeg version 9.1-full_build Copyright (c) 2000-2026 " + "x".repeat(400)
                + "\n[mp4] Actual failure detail at the end";
        FfmpegMediaService failService = new FfmpegMediaService(
                new RestTemplate(), tempDir.toString(), true, "ffmpeg", "ffprobe", 60,
                (cmd, timeout) -> {
                    String joined = String.join(" ", cmd);
                    if (cmd.contains("-version")) return new FfmpegMediaService.CommandResult(0, "ok");
                    if (joined.contains("stream=width,height")) return new FfmpegMediaService.CommandResult(0, "1280x720");
                    if (joined.contains("stream=codec_type")) return new FfmpegMediaService.CommandResult(0, "audio");
                    if (joined.contains("format=duration")) return new FfmpegMediaService.CommandResult(0, "5.0");
                    return new FfmpegMediaService.CommandResult(1, longBanner);
                }
        );
        FfmpegMediaService.MixOutcome failOut = failService.stitchClipsToFile(
                List.of("/uploads/media/clip1.mp4", "/uploads/media/clip2.mp4"),
                "16:9",
                true,
                "failpair"
        );
        assertFalse(failOut.success());
        assertTrue(failOut.errorMessage().contains("Actual failure detail at the end"));
    }
}
