package com.example.myapp.features.automation;

import com.example.myapp.features.aieditor.AiEditorProjectRepository;
import com.example.myapp.features.aieditor.AiEditorService;
import com.example.myapp.features.aieditor.dto.AiEditorDtos.*;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.flow.FlowShot;
import com.example.myapp.features.flow.FlowShotRepository;
import com.example.myapp.features.flow.FlowStoryboard;
import com.example.myapp.features.flow.FlowStoryboardRepository;
import com.example.myapp.features.flow.FlowService;
import com.example.myapp.features.flow.dto.FlowDtos.*;
import com.example.myapp.features.generator.AiJobRepository;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.marketing.MarketingConfigService;
import com.example.myapp.features.marketing.MarketingFeatureConfig;
import com.example.myapp.features.marketing.MarketingLlmHelper;
import com.example.myapp.features.script.ScriptLlmClient;
import com.example.myapp.features.voice.VoiceService;
import com.example.myapp.features.voice.dto.VoiceSynthesizeResponse;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletService;
import com.example.myapp.features.workflow.AiWorkflowRepository;
import com.example.myapp.features.workflow.WorkflowService;
import com.example.myapp.features.workflow.dto.WorkflowDtos.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AutomationSuiteTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void flowMerge_concatenatesCompletedShotsAndRecordsLocalJob() {
        FlowStoryboardRepository sbRepo = mock(FlowStoryboardRepository.class);
        FlowShotRepository shotRepo = mock(FlowShotRepository.class);
        AiJobRepository jobRepo = mock(AiJobRepository.class);
        AiJobService aiJobService = mock(AiJobService.class);
        FfmpegMediaService ffmpeg = mock(FfmpegMediaService.class);

        User user = User.builder().id(10L).email("flow@test.com").build();
        FlowStoryboard sb = FlowStoryboard.builder()
                .id(1L).flowUuid("flow_abc").user(user).title("My Flow").build();
        sb.setShots(List.of(
                FlowShot.builder().id(11L).storyboard(sb).title("S1").status("COMPLETED")
                        .outputUrl("/uploads/media/c1.mp4").build(),
                FlowShot.builder().id(12L).storyboard(sb).title("S2").status("COMPLETED")
                        .outputUrl("/uploads/media/c2.mp4").build()
        ));

        when(sbRepo.findByIdAndUserId(1L, 10L)).thenReturn(Optional.of(sb));
        when(ffmpeg.exportConcatenatedVideo(eq(List.of("/uploads/media/c1.mp4", "/uploads/media/c2.mp4")),
                isNull(), isNull(), eq(0.2), eq("flow_flow_abc")))
                .thenReturn(FfmpegMediaService.MixOutcome.ok("/uploads/media/final_flow.mp4"));
        when(aiJobService.recordCompletedLocalJob(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(AiJobResponse.builder().jobUuid("job_flow_merged").build());

        FlowService service = new FlowService(sbRepo, shotRepo, jobRepo, aiJobService, ffmpeg, objectMapper);
        MergeFlowResponse res = service.mergeShots(user, 1L, new MergeFlowRequest());

        assertEquals("/uploads/media/final_flow.mp4", res.getVideoUrl());
        assertEquals(2, res.getClipCount());
        assertEquals("job_flow_merged", res.getJobUuid());
        verify(sbRepo, times(1)).save(sb);
    }

    @Test
    void workflowAiGenerate_settlesActualScenesAndRefundsUnusedReservation() throws Exception {
        AiWorkflowRepository wfRepo = mock(AiWorkflowRepository.class);
        MarketingConfigService cfgSvc = mock(MarketingConfigService.class);
        MarketingLlmHelper llmHelper = mock(MarketingLlmHelper.class);
        WalletService walletService = mock(WalletService.class);
        VoiceService voiceService = mock(VoiceService.class);
        FfmpegMediaService ffmpeg = mock(FfmpegMediaService.class);
        AiJobService aiJobService = mock(AiJobService.class);

        when(cfgSvc.getOrCreateConfig()).thenReturn(MarketingFeatureConfig.builder()
                .workflowAiCostPerScene(new BigDecimal("100.00"))
                .workflowEditCost(new BigDecimal("149.00"))
                .build());
        when(walletService.getOrCreateWallet(any()))
                .thenReturn(Wallet.builder().balance(new BigDecimal("900.00")).reserved(BigDecimal.ZERO).build());

        String sampleJson = """
                {
                  "title": "Quảng cáo Cafe",
                  "nodes": [
                    {"id":"t1","type":"TEXT","title":"Style","text":"Warm lighting"},
                    {"id":"v1","type":"VIDEO","title":"Cảnh 1","prompt":"Rót cà phê","narrationText":"Xin chào"}
                  ],
                  "edges": [{"id":"e1","source":"t1","target":"v1"}]
                }
                """;
        when(llmHelper.complete(anyString(), anyString(), anyString(), eq("vi"), anyInt()))
                .thenReturn(new ScriptLlmClient.RawCompletionResult(sampleJson, List.of(), "mock", null, null));
        when(llmHelper.parseJsonResult(anyString())).thenReturn(objectMapper.readTree(sampleJson));

        WorkflowService service = new WorkflowService(
                wfRepo, cfgSvc, llmHelper, walletService, voiceService, ffmpeg, aiJobService, objectMapper
        );
        User user = User.builder().id(11L).email("wf@test.com").build();
        AiGenerateWorkflowResponse out = service.aiGenerate(user, AiGenerateWorkflowRequest.builder()
                .inputType("idea")
                .prompt("Quảng cáo cà phê 10s")
                .sceneCount(4)
                .duration("5s")
                .aspectRatio("9:16")
                .build());

        assertEquals("Quảng cáo Cafe", out.getTitle());
        assertEquals(1, out.getSceneCount());
        assertEquals(0, new BigDecimal("100.00").compareTo(out.getChargedCredits()));
        assertEquals(0, new BigDecimal("300.00").compareTo(out.getRefundedCredits()));
        verify(walletService).reserveCredits(eq(user), eq(new BigDecimal("400.00")), anyString());
        verify(walletService).settleCredits(eq(user), eq(new BigDecimal("100.00")), anyString());
        verify(walletService).refundCredits(eq(user), eq(new BigDecimal("300.00")), anyString());
    }

    @Test
    void aiEditorPlanAndRender_clampsEdlAndInvokesFfmpegTimeline() throws Exception {
        AiEditorProjectRepository projRepo = mock(AiEditorProjectRepository.class);
        MarketingConfigService cfgSvc = mock(MarketingConfigService.class);
        MarketingLlmHelper llmHelper = mock(MarketingLlmHelper.class);
        FfmpegMediaService ffmpeg = mock(FfmpegMediaService.class);
        VoiceService voiceService = mock(VoiceService.class);
        WalletService walletService = mock(WalletService.class);
        AiJobService aiJobService = mock(AiJobService.class);

        when(cfgSvc.getOrCreateConfig()).thenReturn(MarketingFeatureConfig.builder()
                .aiEditorPlanCost(new BigDecimal("490.00"))
                .build());
        when(ffmpeg.isAvailable()).thenReturn(true);
        when(ffmpeg.probeMediaUrl("/uploads/media/raw.mp4"))
                .thenReturn(new FfmpegMediaService.VideoStreamInfo(1080, 1920, true, 10.0));
        when(walletService.getOrCreateWallet(any()))
                .thenReturn(Wallet.builder().balance(new BigDecimal("500.00")).reserved(BigDecimal.ZERO).build());

        String planJson = """
                {
                  "scenes": [
                    {"mediaIndex": 0, "startSec": 0.0, "endSec": 18.0, "overlayText": "OPEN", "voiceoverText": "Cảnh mở đầu"}
                  ]
                }
                """;
        when(llmHelper.complete(anyString(), anyString(), anyString(), eq("vi"), anyInt()))
                .thenReturn(new ScriptLlmClient.RawCompletionResult(planJson, List.of(), "mock", null, null));
        when(llmHelper.parseJsonResult(anyString())).thenReturn(objectMapper.readTree(planJson));
        when(voiceService.synthesize(any(), any())).thenReturn(VoiceSynthesizeResponse.builder()
                .audioUrl("/uploads/media/vo.mp3").durationSeconds(2.5).costCredits(BigDecimal.TEN).build());
        when(ffmpeg.renderAiEditorTimeline(any())).thenReturn(FfmpegMediaService.MixOutcome.ok("/uploads/media/final_ed.mp4"));
        when(aiJobService.recordCompletedLocalJob(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(AiJobResponse.builder().jobUuid("job_ed_1").build());

        AiEditorService service = new AiEditorService(
                projRepo, cfgSvc, llmHelper, ffmpeg, voiceService, walletService, aiJobService, objectMapper,
                mock(com.example.myapp.features.upload.MediaOwnershipService.class)
        );
        User user = User.builder().id(12L).email("ed@test.com").build();
        List<AiEditorMediaInput> inputs = List.of(
                AiEditorMediaInput.builder().url("/uploads/media/raw.mp4").mediaType("VIDEO").name("raw.mp4").build()
        );

        PlanAiEditorResponse planned = service.planEdl(user, PlanAiEditorRequest.builder()
                .prompt("Dựng highlight 10s")
                .aspectRatio("9:16")
                .targetDuration("15s")
                .style("TikTok nhanh")
                .enableVoiceover(true)
                .sourceMedia(inputs)
                .build());

        assertEquals(1, planned.getEdl().size());
        // Clamped from 18.0 down to probed 10.0
        assertEquals(10.0, planned.getEdl().get(0).getEndSec(), 0.01);

        RenderAiEditorResponse rendered = service.renderProject(user, RenderAiEditorRequest.builder()
                .editorUuid(planned.getEditorUuid())
                .aspectRatio("9:16")
                .enableVoiceover(true)
                .enableSubtitles(true)
                .provider("leonix-free")
                .sourceMedia(planned.getProbedMedia())
                .edl(planned.getEdl())
                .build());

        assertEquals("/uploads/media/final_ed.mp4", rendered.getVideoUrl());
        assertNotNull(rendered.getSrtContent());
        verify(ffmpeg, times(1)).renderAiEditorTimeline(any());
    }
}
