package com.example.myapp.features.dubbing;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.dubbing.dto.*;
import com.example.myapp.features.gateway.AiCapabilityRepository;
import com.example.myapp.features.gateway.AiUpstreamEndpointRepository;
import com.example.myapp.features.generator.AiJobRepository;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.marketing.MarketingConfigService;
import com.example.myapp.features.marketing.MarketingLlmHelper;
import com.example.myapp.features.script.ScriptLlmClient;
import com.example.myapp.features.voice.VoiceService;
import com.example.myapp.features.voice.dto.VoiceQuoteRequest;
import com.example.myapp.features.voice.dto.VoiceQuoteResponse;
import com.example.myapp.features.voice.dto.VoiceSynthesizeResponse;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DubbingServiceTest {

    @Test
    void parseSrtSegments_parsesTimingAndMultilineCaptionsCleanly() {
        String srt = """
                1
                00:00:00,500 --> 00:00:02,250
                Hello everyone

                2
                00:00:02,500 --> 00:00:05,000
                Welcome to LeoNix
                Studio!
                """;
        List<DubSegmentDto> segments = DubbingService.parseSrtSegments(srt);
        assertEquals(2, segments.size());
        assertEquals(0.5, segments.get(0).getStartSec(), 0.01);
        assertEquals(2.25, segments.get(0).getEndSec(), 0.01);
        assertEquals("Hello everyone", segments.get(0).getSourceText());
        assertEquals("Welcome to LeoNix Studio!", segments.get(1).getSourceText());
    }

    @Test
    void translateAndRenderDub_reusesLlmHelperVoiceServiceAndFfmpeg() throws Exception {
        FfmpegMediaService ffmpeg = mock(FfmpegMediaService.class);
        VoiceService voiceService = mock(VoiceService.class);
        AiJobService aiJobService = mock(AiJobService.class);
        MarketingLlmHelper llmHelper = mock(MarketingLlmHelper.class);
        WalletService walletService = mock(WalletService.class);

        when(ffmpeg.isAvailable()).thenReturn(true);
        when(ffmpeg.probeMediaUrl(anyString()))
                .thenReturn(new FfmpegMediaService.VideoStreamInfo(1280, 720, true, 6.0));
        when(ffmpeg.renderDubbedVideo(any()))
                .thenReturn(FfmpegMediaService.MixOutcome.ok("/uploads/media/dub_out.mp4"));

        when(llmHelper.complete(anyString(), anyString(), anyString(), eq("vi"), anyInt()))
                .thenReturn(new ScriptLlmClient.RawCompletionResult("{}", List.of(), "mock", null, null));
        when(llmHelper.parseJsonResult(anyString()))
                .thenReturn(new ObjectMapper().readTree("{\"translations\":[\"Xin chào cả nhà\"]}"));

        when(voiceService.synthesize(any(), any()))
                .thenReturn(VoiceSynthesizeResponse.builder()
                        .audioUrl("/uploads/media/seg_1.mp3")
                        .durationSeconds(1.5)
                        .costCredits(BigDecimal.ZERO)
                        .build());
        when(voiceService.calculateQuote(any(), any(VoiceQuoteRequest.class)))
                .thenReturn(VoiceQuoteResponse.builder().totalCredits(BigDecimal.ZERO).totalCharacters(16).build());
        when(walletService.getOrCreateWallet(any()))
                .thenReturn(Wallet.builder().balance(new BigDecimal("100.00")).reserved(BigDecimal.ZERO).build());
        doNothing().when(walletService).reserveCredits(any(), any(), anyString());
        doNothing().when(walletService).settleCredits(any(), any(), anyString());
        doNothing().when(walletService).refundCredits(any(), any(), anyString());

        DubbingService service = new DubbingService(
                ffmpeg,
                voiceService,
                aiJobService,
                mock(AiJobRepository.class),
                mock(AiCapabilityRepository.class),
                mock(AiUpstreamEndpointRepository.class),
                mock(MarketingConfigService.class),
                llmHelper,
                walletService,
                new RestTemplate(),
                new ObjectMapper(),
                mock(com.example.myapp.features.upload.MediaOwnershipService.class)
        );

        User user = User.builder().id(1L).email("dub@test.com").build();
        DubTranscribeResponse transcribed = service.transcribe(user, DubTranscribeRequest.builder()
                .srtContent("1\n00:00:00,000 --> 00:00:02,000\nHello everyone\n")
                .build());
        assertEquals("srt", transcribed.getSource());
        assertEquals(1, transcribed.getSegments().size());

        DubTranslateResponse translated = service.translate(user, DubTranslateRequest.builder()
                .sourceLanguage("en").targetLanguage("vi").engine("LLM")
                .segments(transcribed.getSegments())
                .build());
        assertEquals("Xin chào cả nhà", translated.getSegments().get(0).getTranslatedText());

        DubRenderResponse rendered = service.render(user, DubRenderRequest.builder()
                .mediaUrl("/uploads/media/input.mp4")
                .mode("DUB")
                .targetLanguage("vi")
                .provider("leonix-free")
                .modelId("Leonix Free")
                .segments(translated.getSegments())
                .build());
        assertEquals("/uploads/media/dub_out.mp4", rendered.getVideoUrl());
        assertEquals(1, rendered.getSegmentCount());
        verify(ffmpeg, times(1)).renderDubbedVideo(any());
        verify(aiJobService, times(1)).recordCompletedLocalJob(
                eq(user), eq("VIDEO"), eq("dub"), any(), any(), anyString(), eq("/uploads/media/dub_out.mp4"), anyString(), any());
    }
}
