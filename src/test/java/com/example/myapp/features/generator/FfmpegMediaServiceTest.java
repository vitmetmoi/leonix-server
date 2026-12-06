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
}
