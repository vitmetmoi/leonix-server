package com.example.myapp.features.tools;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.tools.dto.FreeMediaToolsDtos.StitchRequest;
import com.example.myapp.features.tools.dto.FreeMediaToolsDtos.StitchResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FreeMediaToolsTest {

    @Test
    void socialValidateAndDetectPlatform_acceptsAllSixPlatformsAndBlocksSsrf() {
        SocialDownloadService svc = new SocialDownloadService(new RestTemplate(), new ObjectMapper(), new com.example.myapp.config.OutboundUrlValidator());

        assertEquals("tiktok", svc.validateAndDetectPlatform("https://www.tiktok.com/@user/video/123"));
        assertEquals("douyin", svc.validateAndDetectPlatform("https://v.douyin.com/abcdef/"));
        assertEquals("youtube", svc.validateAndDetectPlatform("https://youtu.be/dQw4w9WgXcQ"));
        assertEquals("facebook", svc.validateAndDetectPlatform("https://fb.watch/abc123/"));
        assertEquals("instagram", svc.validateAndDetectPlatform("https://www.instagram.com/reel/abc123/"));
        assertEquals("x", svc.validateAndDetectPlatform("https://x.com/elonmusk/status/123"));

        assertThrows(IllegalArgumentException.class, () -> svc.validateAndDetectPlatform("http://localhost:8080/video.mp4"));
        assertThrows(IllegalArgumentException.class, () -> svc.validateAndDetectPlatform("https://127.0.0.1/test.mp4"));
        assertThrows(IllegalArgumentException.class, () -> svc.validateAndDetectPlatform("https://evil.example.com/video"));
    }

    @Test
    void stitchVideos_requiresTwoClipsAndConditionallySavesLibraryAsset() {
        FfmpegMediaService ffmpeg = mock(FfmpegMediaService.class);
        AiJobService jobService = mock(AiJobService.class);
        FreeMediaToolsService service = new FreeMediaToolsService(
                ffmpeg, jobService, mock(com.example.myapp.features.upload.MediaOwnershipService.class));
        User user = User.builder().id(5L).email("tools@test.com").build();

        assertThrows(IllegalArgumentException.class, () ->
                service.stitchVideos(user, StitchRequest.builder().clipUrls(List.of("/uploads/media/only1.mp4")).build()));

        when(ffmpeg.stitchClipsToFile(eq(List.of("/uploads/media/a.mp4", "/uploads/media/b.mp4")),
                eq("9:16"), eq(true), anyString()))
                .thenReturn(FfmpegMediaService.MixOutcome.ok("/uploads/media/stitch_out.mp4"));
        when(jobService.recordCompletedLocalJob(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(AiJobResponse.builder().jobUuid("job_stitch_1").build());

        StitchResponse noLib = service.stitchVideos(user, StitchRequest.builder()
                .clipUrls(List.of("/uploads/media/a.mp4", "/uploads/media/b.mp4"))
                .aspectRatio("9:16")
                .muteOriginal(true)
                .saveToLibrary(false)
                .build());
        assertEquals("/uploads/media/stitch_out.mp4", noLib.getVideoUrl());
        verify(jobService, never()).recordCompletedLocalJob(any(), any(), any(), any(), any(), any(), any(), any(), any());

        StitchResponse withLib = service.stitchVideos(user, StitchRequest.builder()
                .clipUrls(List.of("/uploads/media/a.mp4", "/uploads/media/b.mp4"))
                .aspectRatio("9:16")
                .muteOriginal(true)
                .saveToLibrary(true)
                .build());
        assertEquals("job_stitch_1", withLib.getJobUuid());
        verify(jobService, times(1)).recordCompletedLocalJob(eq(user), eq("VIDEO"), eq("free_stitch"),
                anyString(), anyString(), anyString(), eq("/uploads/media/stitch_out.mp4"), isNull(), eq(BigDecimal.ZERO));
    }
}
