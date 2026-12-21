package com.example.myapp.features.sales;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.gateway.AiGatewayService;
import com.example.myapp.features.gateway.AiModel;
import com.example.myapp.features.gateway.AiModelRepository;
import com.example.myapp.features.generator.AiJob;
import com.example.myapp.features.generator.AiJobRepository;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.sales.dto.*;
import com.example.myapp.features.script.ScriptConfigRepository;
import com.example.myapp.features.script.ScriptLlmClient;
import com.example.myapp.features.wallet.WalletService;
import com.example.myapp.features.wallet.dto.WalletResponse;
import com.example.myapp.features.workspace.ProjectRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SalesServiceImplTest {

    @Mock
    private SalesEditorDraftRepository draftRepository;
    @Mock
    private SalesStoryboardRepository storyboardRepository;
    @Mock
    private AiModelRepository aiModelRepository;
    @Mock
    private AiGatewayService aiGatewayService;
    @Mock
    private AiJobService aiJobService;
    @Mock
    private AiJobRepository aiJobRepository;
    @Mock
    private ScriptConfigRepository scriptConfigRepository;
    @Mock
    private ScriptLlmClient scriptLlmClient;
    @Mock
    private WalletService walletService;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private FfmpegMediaService ffmpegMediaService;

    @InjectMocks
    private SalesServiceImpl salesService;

    private User user;
    private AiModel videoModel;

    @BeforeEach
    void setUp() {
        user = User.builder().id(10L).email("creator@leonix.ai").fullName("Creator").build();
        videoModel = AiModel.builder()
                .id("xai/grok-imagine-video")
                .name("Grok Imagine Video")
                .serviceType("VIDEO")
                .capabilities("{\"modes\":[\"t2v\",\"i2v\"]}")
                .isActive(true)
                .isMaintenance(false)
                .build();
    }

    @Test
    void createStoryboard_requiresProductInput() {
        CreateSalesStoryboardRequest req = CreateSalesStoryboardRequest.builder()
                .modelId("xai/grok-imagine-video")
                .build();

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> salesService.createStoryboard(user, req)
        );
        assertTrue(ex.getMessage().contains("bước 1"));
    }

    @Test
    void createStoryboard_synthesizesMultiSceneDraftWithoutInventingPrice() {
        when(aiModelRepository.findById("xai/grok-imagine-video")).thenReturn(Optional.of(videoModel));
        when(aiGatewayService.calculatePrice(eq("xai/grok-imagine-video"), anyString(), any(), any(), any()))
                .thenReturn(BigDecimal.valueOf(630));
        when(scriptConfigRepository.findByConfigKey("DEFAULT")).thenReturn(Optional.empty());
        when(storyboardRepository.save(any(SalesStoryboard.class))).thenAnswer(inv -> {
            SalesStoryboard sb = inv.getArgument(0);
            sb.setId(1L);
            return sb;
        });
        when(walletService.getWalletResponse(user))
                .thenReturn(WalletResponse.builder().available(BigDecimal.valueOf(10000)).build());

        CreateSalesStoryboardRequest req = CreateSalesStoryboardRequest.builder()
                .productName("Serum Vitamin C")
                .productImages(List.of("/api/uploads/serum.png"))
                .sceneCount(2)
                .scriptStyle("ugc-review")
                .templateId("hook-sp-benefit-cta")
                .modelId("xai/grok-imagine-video")
                .duration("10s")
                .resolution("720p")
                .aspectRatio("9:16")
                .build();

        SalesStoryboardResponse res = salesService.createStoryboard(user, req);

        assertEquals("DRAFT", res.getStatus());
        assertEquals(2, res.getScenes().size());
        assertEquals(BigDecimal.valueOf(1260), res.getEstimatedCost());
        for (SalesSceneDto scene : res.getScenes()) {
            assertFalse(scene.getVoiceoverText().contains("199000"));
            assertFalse(scene.getVoiceoverText().contains("giảm giá"));
        }
        verify(aiJobService, never()).createVideoJob(any(), any());
    }

    @Test
    void analyzeProductUrl_extractsShopeeSlugCleanly() {
        SalesAnalyzeProductRequest req = SalesAnalyzeProductRequest.builder()
                .urlOrText("https://shopee.vn/Serum-Vitamin-C-lam-sang-da-i.12345.67890?sp_atk=abc")
                .build();

        SalesAnalyzeProductResponse res = salesService.analyzeProductUrl(req);
        assertEquals("Shopee", res.getPlatform());
        assertTrue(res.getProductName().toLowerCase().contains("serum vitamin c"));
    }

    @Test
    void renderStoryboard_dispatchesJobsPerScene() {
        when(aiModelRepository.findById("xai/grok-imagine-video")).thenReturn(Optional.of(videoModel));
        SalesStoryboard board = SalesStoryboard.builder()
                .id(2L)
                .storyboardUuid("sales_abc123")
                .user(user)
                .productName("Cà phê rang mộc")
                .productImagesJson("[\"/api/uploads/coffee.png\"]")
                .contextImagesJson("[]")
                .scriptStyle("pov")
                .templateId("pov-tiktok-shop")
                .voiceId("nu-mien-bac")
                .videoModelId("xai/grok-imagine-video")
                .videoModelName("Grok Imagine Video")
                .duration("10s")
                .resolution("720p")
                .aspectRatio("9:16")
                .scenesJson("[{\"sceneNumber\":1,\"title\":\"Hook\",\"visualPrompt\":\"Hold coffee\",\"voiceoverText\":\"Thử ngay\",\"status\":\"DRAFT\",\"progress\":0}]")
                .status("DRAFT")
                .build();

        when(storyboardRepository.findByStoryboardUuidAndUserId("sales_abc123", 10L))
                .thenReturn(Optional.of(board));
        when(aiJobService.createVideoJob(eq(user), any())).thenReturn(
                AiJobResponse.builder()
                        .jobUuid("job_vid1")
                        .status("PROCESSING")
                        .progress(25)
                        .costCredits(BigDecimal.valueOf(630))
                        .build()
        );
        when(storyboardRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(walletService.getWalletResponse(user))
                .thenReturn(WalletResponse.builder().available(BigDecimal.valueOf(9370)).build());

        SalesStoryboardResponse res = salesService.renderStoryboard(user, "sales_abc123", new RenderSalesStoryboardRequest());
        assertEquals("RENDERING", res.getStatus());
        assertEquals("job_vid1", res.getScenes().get(0).getVideoJobUuid());
        verify(aiJobService, times(1)).createVideoJob(eq(user), any());
    }

    @Test
    void renderStoryboard_passesGeneratedStillEvenBeforeStillApproval() {
        when(aiModelRepository.findById("xai/grok-imagine-video")).thenReturn(Optional.of(videoModel));
        SalesStoryboard board = SalesStoryboard.builder()
                .id(4L)
                .storyboardUuid("sales_still_ref")
                .user(user)
                .productName("Coffee")
                .productImagesJson("[]")
                .contextImagesJson("[]")
                .videoModelId("xai/grok-imagine-video")
                .duration("10s")
                .resolution("720p")
                .aspectRatio("9:16")
                .scenesJson("[{\"sceneNumber\":1,\"title\":\"Hook\",\"visualPrompt\":\"Use still\",\"status\":\"DRAFT\",\"stillImageUrl\":\"/uploads/still.png\",\"stillApproved\":false}]")
                .status("DRAFT")
                .build();
        when(storyboardRepository.findByStoryboardUuidAndUserId("sales_still_ref", 10L)).thenReturn(Optional.of(board));
        when(aiJobService.createVideoJob(eq(user), any())).thenReturn(
                AiJobResponse.builder().jobUuid("job_still_ref").status("PROCESSING").progress(25).build());
        when(storyboardRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(walletService.getWalletResponse(user)).thenReturn(WalletResponse.builder().available(BigDecimal.valueOf(1000)).build());

        salesService.renderStoryboard(user, "sales_still_ref", new RenderSalesStoryboardRequest());

        ArgumentCaptor<com.example.myapp.features.generator.dto.CreateVideoJobRequest> captor = ArgumentCaptor.forClass(com.example.myapp.features.generator.dto.CreateVideoJobRequest.class);
        verify(aiJobService).createVideoJob(eq(user), captor.capture());
        assertTrue(captor.getValue().getReferenceImages().contains("/uploads/still.png"));
    }

    @Test
    void getQueue_autoMixesCompletedSceneAndPreservesRawOutputUrl() {
        SalesStoryboard board = SalesStoryboard.builder()
                .id(3L)
                .storyboardUuid("sales_mix1")
                .user(user)
                .productName("Serum C")
                .scriptStyle("ugc-review")
                .templateId("hook-sp-benefit-cta")
                .sceneCount(1)
                .videoModelId("xai/grok-imagine-video")
                .musicTrackJson("{\"id\":\"trk1\",\"title\":\"Enlivening\",\"url\":\"https://cdn.example/trk1.mp3\"}")
                .bgmVolume(0.20)
                .scenesJson("[{\"sceneNumber\":1,\"title\":\"Hook\",\"visualPrompt\":\"P\",\"voiceoverText\":\"V\",\"videoJobUuid\":\"job_m1\",\"status\":\"PROCESSING\",\"progress\":50}]")
                .status("RENDERING")
                .build();

        AiJob finishedJob = AiJob.builder()
                .jobUuid("job_m1")
                .status("COMPLETED")
                .progress(100)
                .outputMediaUrl("/uploads/media/raw_m1.mp4")
                .costCredits(BigDecimal.valueOf(630))
                .build();

        when(storyboardRepository.findByUserIdOrderByCreatedAtDesc(eq(10L), any(Pageable.class)))
                .thenReturn(List.of(board));
        when(aiJobRepository.findByJobUuidInAndUserId(List.of("job_m1"), 10L))
                .thenReturn(List.of(finishedJob));
        when(ffmpegMediaService.isAvailable()).thenReturn(true);
        when(ffmpegMediaService.mixBackgroundMusic(
                "/uploads/media/raw_m1.mp4",
                "https://cdn.example/trk1.mp3",
                "trk1",
                0.20,
                "sales_mix1_s1"
        )).thenReturn(FfmpegMediaService.MixOutcome.ok("/uploads/media/mixed_sales_mix1_s1.mp4"));
        when(storyboardRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(walletService.getWalletResponse(user))
                .thenReturn(WalletResponse.builder().available(BigDecimal.valueOf(5000)).build());

        List<SalesStoryboardResponse> firstPoll = salesService.getQueue(user, 20);
        assertEquals(1, firstPoll.size());
        SalesSceneDto sceneAfterFirst = firstPoll.get(0).getScenes().get(0);
        assertEquals("/uploads/media/mixed_sales_mix1_s1.mp4", sceneAfterFirst.getOutputUrl());
        assertEquals("/uploads/media/raw_m1.mp4", sceneAfterFirst.getRawOutputUrl());
        assertTrue(Boolean.TRUE.equals(sceneAfterFirst.getMusicMixed()));

        // Second poll should NOT overwrite the mixed outputUrl or re-run FFmpeg
        List<SalesStoryboardResponse> secondPoll = salesService.getQueue(user, 20);
        assertEquals("/uploads/media/mixed_sales_mix1_s1.mp4", secondPoll.get(0).getScenes().get(0).getOutputUrl());
        verify(ffmpegMediaService, times(1)).mixBackgroundMusic(anyString(), anyString(), anyString(), anyDouble(), anyString());
    }

    @Test
    void mixAudio_reMixesCompletedScenesAtZeroExtraCredits() {
        SalesStoryboard board = SalesStoryboard.builder()
                .id(4L)
                .storyboardUuid("sales_remix")
                .user(user)
                .productName("Son kem lì")
                .scriptStyle("ugc-review")
                .templateId("hook-sp-benefit-cta")
                .sceneCount(1)
                .videoModelId("xai/grok-imagine-video")
                .bgmVolume(0.20)
                .scenesJson("[{\"sceneNumber\":1,\"title\":\"Hook\",\"visualPrompt\":\"P\",\"voiceoverText\":\"V\",\"status\":\"COMPLETED\",\"progress\":100,\"rawOutputUrl\":\"/uploads/media/raw_s1.mp4\",\"outputUrl\":\"/uploads/media/raw_s1.mp4\",\"musicMixed\":false}]")
                .status("COMPLETED")
                .build();

        when(storyboardRepository.findByStoryboardUuidAndUserId("sales_remix", 10L))
                .thenReturn(Optional.of(board));
        when(ffmpegMediaService.mixBackgroundMusic(
                "/uploads/media/raw_s1.mp4",
                "https://cdn.example/upbeat.mp3",
                "trk_up",
                0.35,
                "sales_remix_s1"
        )).thenReturn(FfmpegMediaService.MixOutcome.ok("/uploads/media/mixed_remix.mp4"));
        when(ffmpegMediaService.isAvailable()).thenReturn(true);
        when(storyboardRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(walletService.getWalletResponse(user))
                .thenReturn(WalletResponse.builder().available(BigDecimal.valueOf(5000)).build());

        MixSalesAudioRequest req = MixSalesAudioRequest.builder()
                .musicTrack(Map.of("id", "trk_up", "title", "Upbeat", "url", "https://cdn.example/upbeat.mp3"))
                .bgmVolume(0.35)
                .build();

        SalesStoryboardResponse res = salesService.mixAudio(user, "sales_remix", req);
        assertEquals(0.35, res.getBgmVolume());
        assertEquals("/uploads/media/mixed_remix.mp4", res.getScenes().get(0).getOutputUrl());
        assertTrue(Boolean.TRUE.equals(res.getScenes().get(0).getMusicMixed()));
        verify(aiJobService, never()).createVideoJob(any(), any());
    }

    @Test
    void exportFinalVideo_concatenatesCompletedScenesInOrder() {
        SalesStoryboard board = SalesStoryboard.builder()
                .id(5L)
                .storyboardUuid("sales_exp")
                .user(user)
                .productName("Sữa rửa mặt")
                .scriptStyle("problem-solution")
                .templateId("hook-sp-benefit-cta")
                .sceneCount(2)
                .videoModelId("xai/grok-imagine-video")
                .musicTrackJson("{\"id\":\"trk_e\",\"url\":\"https://cdn.example/exp.mp3\"}")
                .bgmVolume(0.25)
                .scenesJson("[{\"sceneNumber\":2,\"title\":\"C2\",\"status\":\"COMPLETED\",\"progress\":100,\"rawOutputUrl\":\"/uploads/media/raw2.mp4\",\"outputUrl\":\"/uploads/media/mixed2.mp4\",\"musicMixed\":true},{\"sceneNumber\":1,\"title\":\"C1\",\"status\":\"COMPLETED\",\"progress\":100,\"rawOutputUrl\":\"/uploads/media/raw1.mp4\",\"outputUrl\":\"/uploads/media/mixed1.mp4\",\"musicMixed\":true}]")
                .status("COMPLETED")
                .build();

        when(storyboardRepository.findByStoryboardUuidAndUserId("sales_exp", 10L))
                .thenReturn(Optional.of(board));
        when(ffmpegMediaService.exportConcatenatedVideo(
                List.of("/uploads/media/raw1.mp4", "/uploads/media/raw2.mp4"),
                "https://cdn.example/exp.mp3",
                "trk_e",
                0.25,
                "sales_exp"
        )).thenReturn(FfmpegMediaService.MixOutcome.ok("/uploads/media/final_sales_exp.mp4"));
        when(ffmpegMediaService.isAvailable()).thenReturn(true);
        when(storyboardRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(walletService.getWalletResponse(user))
                .thenReturn(WalletResponse.builder().available(BigDecimal.valueOf(5000)).build());

        SalesStoryboardResponse res = salesService.exportFinalVideo(user, "sales_exp", new ExportSalesFinalRequest());
        assertEquals("/uploads/media/final_sales_exp.mp4", res.getFinalVideoUrl());
        assertNull(res.getFinalVideoError());
    }

    @Test
    void createStoryboard_buildsThreeConceptVariantsWithStructuredLocks() {
        when(aiModelRepository.findById("xai/grok-imagine-video")).thenReturn(Optional.of(videoModel));
        when(aiGatewayService.calculatePrice(eq("xai/grok-imagine-video"), anyString(), any(), any(), any()))
                .thenReturn(BigDecimal.valueOf(700));
        when(scriptConfigRepository.findByConfigKey("DEFAULT")).thenReturn(Optional.empty());
        when(storyboardRepository.save(any(SalesStoryboard.class))).thenAnswer(inv -> inv.getArgument(0));
        when(walletService.getWalletResponse(user))
                .thenReturn(WalletResponse.builder().available(BigDecimal.valueOf(10000)).build());

        CreateSalesStoryboardRequest req = CreateSalesStoryboardRequest.builder()
                .productName("Túi xách da bò")
                .productImages(List.of("/api/uploads/bag.png"))
                .sceneCount(1)
                .scriptStyle("ugc-review")
                .templateId("hook-sp-benefit-cta")
                .modelId("xai/grok-imagine-video")
                .duration("10s")
                .resolution("720p")
                .aspectRatio("9:16")
                .build();

        SalesStoryboardResponse res = salesService.createStoryboard(user, req);

        assertEquals("concept", res.getCurrentStep());
        assertEquals("concept-primary", res.getSelectedConceptId());
        assertNotNull(res.getConcepts());
        assertEquals(3, res.getConcepts().size());
        assertEquals("Hook → SP → Lợi ích → CTA", res.getConcepts().get(0).getTitle());
        assertEquals("Biến thể ưu tiên SP", res.getConcepts().get(1).getTitle());
        assertEquals("Biến thể social nhanh", res.getConcepts().get(2).getTitle());

        String primaryPrompt = res.getScenes().get(0).getVisualPrompt();
        assertTrue(primaryPrompt.contains("PRODUCT REFERENCE LOCK"));
        assertTrue(primaryPrompt.contains("IDENTITY LOCK"));
        assertTrue(primaryPrompt.contains("WORLD LOCK"));
        assertTrue(primaryPrompt.contains("CLEAN AD FOOTAGE ONLY"));
        assertTrue(primaryPrompt.contains("Lighting family: golden_hour"));
        assertTrue(primaryPrompt.contains("Shot 1 (0s–2s"));
        assertTrue(primaryPrompt.contains("Shot 4 (8s–10s"));
        assertTrue(primaryPrompt.contains("VOICE LOCK"));
    }

    @Test
    void selectConcept_switchesToSocialFastPromptAndAdvancesStep() {
        when(aiModelRepository.findById("xai/grok-imagine-video")).thenReturn(Optional.of(videoModel));
        when(aiGatewayService.calculatePrice(eq("xai/grok-imagine-video"), anyString(), any(), any(), any()))
                .thenReturn(BigDecimal.valueOf(700));
        when(scriptConfigRepository.findByConfigKey("DEFAULT")).thenReturn(Optional.empty());
        when(storyboardRepository.save(any(SalesStoryboard.class))).thenAnswer(inv -> inv.getArgument(0));
        when(walletService.getWalletResponse(user))
                .thenReturn(WalletResponse.builder().available(BigDecimal.valueOf(10000)).build());

        CreateSalesStoryboardRequest createReq = CreateSalesStoryboardRequest.builder()
                .productName("Son kem lì")
                .productImages(List.of("/api/uploads/lip.png"))
                .sceneCount(1)
                .modelId("xai/grok-imagine-video")
                .duration("10s")
                .build();

        SalesStoryboardResponse created = salesService.createStoryboard(user, createReq);
        SalesStoryboard stored = SalesStoryboard.builder()
                .id(7L)
                .storyboardUuid(created.getStoryboardUuid())
                .user(user)
                .productName("Son kem lì")
                .productImagesJson("[\"/api/uploads/lip.png\"]")
                .contextImagesJson("[]")
                .scriptStyle("ugc-review")
                .templateId("hook-sp-benefit-cta")
                .sceneCount(1)
                .voiceId("nu-mien-bac")
                .videoModelId("xai/grok-imagine-video")
                .duration("10s")
                .currentStep("concept")
                .selectedConceptId("concept-primary")
                .scenesJson("[{\"sceneNumber\":1,\"title\":\"Single 10s\",\"visualPrompt\":\"old\",\"voiceoverText\":\"Thử ngay\",\"status\":\"DRAFT\",\"progress\":0}]")
                .status("DRAFT")
                .build();

        when(storyboardRepository.findByStoryboardUuidAndUserId(created.getStoryboardUuid(), 10L))
                .thenReturn(Optional.of(stored));

        SalesStoryboardResponse switched = salesService.selectConcept(
                user,
                created.getStoryboardUuid(),
                SelectSalesConceptRequest.builder().conceptId("concept-social-fast").build()
        );

        assertEquals("concept-social-fast", switched.getSelectedConceptId());
        assertEquals("scenes", switched.getCurrentStep());
        String updatedPrompt = switched.getScenes().get(0).getVisualPrompt();
        assertTrue(updatedPrompt.contains("Lighting family: natural"));
        assertTrue(updatedPrompt.contains("Fast social energy, handheld feel."));
    }

    @Test
    void qaScene_approvedExtractsLastFrameAndCompletesPipeline() {
        SalesStoryboard board = SalesStoryboard.builder()
                .id(8L)
                .storyboardUuid("sales_qa1")
                .user(user)
                .productName("Serum C")
                .scriptStyle("ugc-review")
                .templateId("hook-sp-benefit-cta")
                .sceneCount(1)
                .videoModelId("xai/grok-imagine-video")
                .currentStep("qa")
                .scenesJson("[{\"sceneNumber\":1,\"title\":\"S1\",\"status\":\"COMPLETED\",\"progress\":100,\"rawOutputUrl\":\"/uploads/media/raw_qa1.mp4\",\"outputUrl\":\"/uploads/media/raw_qa1.mp4\",\"qaStatus\":\"PENDING\"}]")
                .status("COMPLETED")
                .build();

        when(storyboardRepository.findByStoryboardUuidAndUserId("sales_qa1", 10L))
                .thenReturn(Optional.of(board));
        when(ffmpegMediaService.isAvailable()).thenReturn(true);
        when(ffmpegMediaService.extractLastFrame("/uploads/media/raw_qa1.mp4", "sales_qa1_s1"))
                .thenReturn(FfmpegMediaService.MixOutcome.ok("/uploads/media/lastframe_sales_qa1_s1.png"));
        when(storyboardRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(walletService.getWalletResponse(user))
                .thenReturn(WalletResponse.builder().available(BigDecimal.valueOf(5000)).build());

        SalesStoryboardResponse res = salesService.qaScene(
                user,
                "sales_qa1",
                QaSalesSceneRequest.builder().sceneNumber(1).decision("APPROVED").build()
        );

        assertEquals("done", res.getCurrentStep());
        assertEquals("APPROVED", res.getScenes().get(0).getQaStatus());
        assertEquals("/uploads/media/lastframe_sales_qa1_s1.png", res.getScenes().get(0).getLastFrameUrl());
    }

    @Test
    void generateStills_fallsBackToT2iAndPersistsStillImageUrl() {
        AiModel imgModel = AiModel.builder()
                .id("xai/grok-imagine-image")
                .name("Grok Image")
                .serviceType("IMAGE")
                .capabilities("{\"modes\":[\"t2i\",\"i2i\"]}")
                .isActive(true)
                .isMaintenance(false)
                .build();
        SalesStoryboard board = SalesStoryboard.builder()
                .id(9L)
                .storyboardUuid("sales_still1")
                .user(user)
                .productName("Serum C")
                .productImagesJson("[\"/api/uploads/serum.png\"]")
                .contextImagesJson("[]")
                .scriptStyle("ugc-review")
                .templateId("hook-sp-benefit-cta")
                .sceneCount(1)
                .videoModelId("xai/grok-imagine-video")
                .currentStep("storyboard")
                .scenesJson("[{\"sceneNumber\":1,\"title\":\"S1\",\"stillPrompt\":\"Product macro still\",\"status\":\"DRAFT\",\"progress\":0}]")
                .status("DRAFT")
                .build();

        when(storyboardRepository.findByStoryboardUuidAndUserId("sales_still1", 10L))
                .thenReturn(Optional.of(board));
        when(aiModelRepository.findById("xai/grok-imagine-image")).thenReturn(Optional.of(imgModel));
        when(aiJobService.createImageJob(eq(user), argThat(req -> "i2i".equals(req.getMode()))))
                .thenReturn(AiJobResponse.builder().jobUuid("img_fail").status("FAILED").errorMessage("invalid ref url").build());
        when(aiJobService.createImageJob(eq(user), argThat(req -> "t2i".equals(req.getMode()))))
                .thenReturn(AiJobResponse.builder()
                        .jobUuid("img_ok")
                        .status("COMPLETED")
                        .outputUrl("/uploads/media/still_ok.png")
                        .build());
        when(storyboardRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(walletService.getWalletResponse(user))
                .thenReturn(WalletResponse.builder().available(BigDecimal.valueOf(5000)).build());

        SalesStoryboardResponse res = salesService.generateStills(
                user,
                "sales_still1",
                GenerateSalesStillsRequest.builder()
                        .sceneNumbers(List.of(1))
                        .imageModelId("xai/grok-imagine-image")
                        .resolution("1k")
                        .aspectRatio("9:16")
                        .build()
        );

        assertEquals("COMPLETED", res.getScenes().get(0).getStillStatus());
        assertEquals("/uploads/media/still_ok.png", res.getScenes().get(0).getStillImageUrl());
    }

    @Test
    void renderStoryboard_preservesFullStructuredConceptPromptWithout820CharTruncation() {
        when(aiModelRepository.findById("xai/grok-imagine-video")).thenReturn(Optional.of(videoModel));
        when(aiGatewayService.calculatePrice(eq("xai/grok-imagine-video"), anyString(), any(), any(), any()))
                .thenReturn(BigDecimal.valueOf(700));
        when(scriptConfigRepository.findByConfigKey("DEFAULT")).thenReturn(Optional.empty());
        when(storyboardRepository.save(any(SalesStoryboard.class))).thenAnswer(inv -> inv.getArgument(0));
        when(walletService.getWalletResponse(user))
                .thenReturn(WalletResponse.builder().available(BigDecimal.valueOf(10000)).build());

        CreateSalesStoryboardRequest createReq = CreateSalesStoryboardRequest.builder()
                .productName("Túi xách da bò")
                .productImages(List.of("/api/uploads/bag.png"))
                .sceneCount(1)
                .templateId("hook-sp-benefit-cta")
                .modelId("xai/grok-imagine-video")
                .duration("10s")
                .build();
        SalesStoryboardResponse created = salesService.createStoryboard(user, createReq);
        String fullConceptPrompt = created.getScenes().get(0).getVisualPrompt();
        assertTrue(fullConceptPrompt.length() > 2500);

        SalesStoryboard stored = SalesStoryboard.builder()
                .id(11L)
                .storyboardUuid(created.getStoryboardUuid())
                .user(user)
                .productName("Túi xách da bò")
                .productImagesJson("[\"/api/uploads/bag.png\"]")
                .contextImagesJson("[]")
                .scriptStyle("ugc-review")
                .templateId("hook-sp-benefit-cta")
                .sceneCount(1)
                .voiceId("nu-mien-bac")
                .videoModelId("xai/grok-imagine-video")
                .duration("10s")
                .scenesJson("[{\"sceneNumber\":1,\"title\":\"Single 10s\",\"visualPrompt\":"
                        + "\"" + fullConceptPrompt.replace("\"", "\\\"").replace("\n", "\\n") + "\""
                        + ",\"voiceoverText\":\"Thử ngay\",\"status\":\"DRAFT\",\"progress\":0}]")
                .status("DRAFT")
                .build();

        when(storyboardRepository.findByStoryboardUuidAndUserId(created.getStoryboardUuid(), 10L))
                .thenReturn(Optional.of(stored));
        when(aiJobService.createVideoJob(eq(user), any())).thenReturn(
                AiJobResponse.builder().jobUuid("vid_full1").status("PROCESSING").progress(25).build()
        );

        salesService.renderStoryboard(user, created.getStoryboardUuid(), new RenderSalesStoryboardRequest());

        verify(aiJobService).createVideoJob(eq(user), argThat(req ->
                req.getPrompt().length() > 2500
                        && req.getPrompt().contains("IDENTITY LOCK")
                        && req.getPrompt().contains("Shot 1 (0s–2s")
                        && req.getPrompt().contains("Shot 4 (8s–10s")
                        && req.getPrompt().contains("Global continuity:")
                        && req.getPrompt().contains("VOICE LOCK — DO NOT reinterpret")
        ));
    }

    @Test
    void updateTvcSettings_preserveLogoStripsAllProductLogoTextFromConceptsAndScenes() {
        when(aiModelRepository.findById("xai/grok-imagine-video")).thenReturn(Optional.of(videoModel));
        when(aiGatewayService.calculatePrice(eq("xai/grok-imagine-video"), anyString(), any(), any(), any()))
                .thenReturn(BigDecimal.valueOf(700));
        when(scriptConfigRepository.findByConfigKey("DEFAULT")).thenReturn(Optional.empty());
        when(storyboardRepository.save(any(SalesStoryboard.class))).thenAnswer(inv -> inv.getArgument(0));
        when(walletService.getWalletResponse(user))
                .thenReturn(WalletResponse.builder().available(BigDecimal.valueOf(10000)).build());

        CreateSalesStoryboardRequest createReq = CreateSalesStoryboardRequest.builder()
                .productName("Túi xách da bò")
                .productImages(List.of("/api/uploads/bag.png"))
                .sceneCount(1)
                .templateId("hook-sp-benefit-cta")
                .modelId("xai/grok-imagine-video")
                .duration("10s")
                .build();
        SalesStoryboardResponse created = salesService.createStoryboard(user, createReq);

        // Default is now "preserve": omits product-label reserve/logo instructions out of the box
        assertEquals("preserve", created.getTvcSettings().getLogoMode());
        assertFalse(created.getScenes().get(0).getVisualPrompt().contains("PRODUCT LABEL — RESERVE CLEAN SPACE"));

        SalesStoryboard stored = SalesStoryboard.builder()
                .id(12L)
                .storyboardUuid(created.getStoryboardUuid())
                .user(user)
                .productName("Túi xách da bò")
                .productImagesJson("[\"/api/uploads/bag.png\"]")
                .contextImagesJson("[]")
                .scriptStyle("ugc-review")
                .templateId("hook-sp-benefit-cta")
                .sceneCount(1)
                .voiceId("nu-mien-bac")
                .videoModelId("xai/grok-imagine-video")
                .duration("10s")
                .aspectRatio("9:16")
                .selectedConceptId("concept-primary")
                .scenesJson("[{\"sceneNumber\":1,\"title\":\"Single 10s\",\"visualPrompt\":\"draft\",\"stillStatus\":\"NONE\",\"status\":\"DRAFT\",\"progress\":0}]")
                .tvcSettingsJson("{\"logoMode\":\"placeholder\",\"keepCharacterConsistent\":true}")
                .status("DRAFT")
                .build();

        when(storyboardRepository.findByStoryboardUuidAndUserId(created.getStoryboardUuid(), 10L))
                .thenReturn(Optional.of(stored));

        SalesStoryboardResponse updated = salesService.updateTvcSettings(
                user,
                created.getStoryboardUuid(),
                SalesTvcSettingsDto.builder().logoMode("preserve").build()
        );

        assertEquals("preserve", updated.getTvcSettings().getLogoMode());
        List<String> allPrompts = new java.util.ArrayList<>();
        allPrompts.add(updated.getScenes().get(0).getVisualPrompt());
        allPrompts.add(updated.getScenes().get(0).getStillPrompt());
        for (SalesConceptDto c : updated.getConcepts()) {
            allPrompts.add(c.getConceptPromptPreview());
            if (c.getScenes() != null && !c.getScenes().isEmpty()) {
                allPrompts.add(c.getScenes().get(0).getVisualPrompt());
                allPrompts.add(c.getScenes().get(0).getStillPrompt());
            }
        }

        for (String p : allPrompts) {
            assertNotNull(p);
            String lower = p.toLowerCase(java.util.Locale.ROOT);
            assertFalse(lower.contains("product label — reserve clean space"), "Should remove label reserve: " + p);
            assertFalse(lower.contains("front label area"), "Should remove front label area: " + p);
            assertFalse(lower.contains("clean label area"), "Should remove clean label area: " + p);
            assertFalse(lower.contains("composited in post"), "Should remove post composite text: " + p);
            assertFalse(lower.contains("wordmark"), "Should remove wordmark text: " + p);
            assertFalse(lower.contains("printed brand logo"), "Should remove printed brand logo text: " + p);
            assertFalse(lower.contains("original product logo"), "Should remove original product logo text: " + p);
            assertFalse(lower.contains("packaging graphics"), "Should remove packaging graphics text: " + p);
            assertFalse(lower.contains("logo / cta"), "Should remove logo/CTA text: " + p);
            assertFalse(lower.contains("khung hero"), "Should remove hero zone text: " + p);
            assertFalse(lower.contains("no drawn logo"), "Should remove drawn logo text: " + p);
        }
        assertTrue(updated.getScenes().get(0).getVisualPrompt().contains("PRODUCT REFERENCE LOCK — HIGHEST PRIORITY"));

        // Also verify legacy Shot 4 placeholder text saved on FAILED scene is stripped cleanly on update & mapToResponse
        stored.setScenesJson("[{\"sceneNumber\":1,\"title\":\"Single 10s\",\"visualPrompt\":\"Shot 4 (8s–10s, CTA, close-up, 50mm feel, static hero hold with a clean label area for the logo added in post): Woman. Hero product — Sản phẩm tham chiếu. product hero hold, shallow DOF, no on-screen text. Constraints: clean unobstructed packaging label area reserved for a real logo in post, no on-screen text and no drawn logos, stable product geometry, no deformation or flicker. Environment: same world lock. Beat intent: Giữ khung hero sạch cho logo / CTA overlay. Product packaging keeps a clean, unobstructed front label area; do not draw any logo, wordmark or brand lettering.\",\"stillStatus\":\"NONE\",\"status\":\"FAILED\",\"progress\":0}]");
        SalesStoryboardResponse syncedFailed = salesService.updateTvcSettings(
                user,
                created.getStoryboardUuid(),
                SalesTvcSettingsDto.builder().logoMode("preserve").build()
        );
        String failedPromptLower = syncedFailed.getScenes().get(0).getVisualPrompt().toLowerCase(java.util.Locale.ROOT);
        assertFalse(failedPromptLower.contains("clean label area"));
        assertFalse(failedPromptLower.contains("khung hero"));
        assertFalse(failedPromptLower.contains("no drawn logo"));
    }

    @Test
    void createStoryboard_autoGeneratesSpokenCtaForHookSpBenefitCtaTemplateWithoutCtaInput() {
        when(aiModelRepository.findById("xai/grok-imagine-video")).thenReturn(Optional.of(videoModel));
        when(aiGatewayService.calculatePrice(eq("xai/grok-imagine-video"), anyString(), any(), any(), any()))
                .thenReturn(BigDecimal.valueOf(700));
        when(scriptConfigRepository.findByConfigKey("DEFAULT")).thenReturn(Optional.empty());
        when(storyboardRepository.save(any(SalesStoryboard.class))).thenAnswer(inv -> inv.getArgument(0));
        when(walletService.getWalletResponse(user))
                .thenReturn(WalletResponse.builder().available(BigDecimal.valueOf(10000)).build());

        // User does NOT pass ctaText manually — only picks hook-sp-benefit-cta + sellingPrice + USP
        CreateSalesStoryboardRequest req = CreateSalesStoryboardRequest.builder()
                .productName("Túi xách da bò")
                .productImages(List.of("/api/uploads/bag.png"))
                .sellingPrice("145000")
                .uspText("Chất liệu da bò cực bền, đã được kiểm chứng theo năm tháng.")
                .sceneCount(1)
                .templateId("hook-sp-benefit-cta")
                .modelId("xai/grok-imagine-video")
                .duration("10s")
                .build();

        SalesStoryboardResponse res = salesService.createStoryboard(user, req);

        assertEquals("Chốt ngay, chỉ 145 nghìn.", res.getTvcSettings().getCtaText());
        assertEquals(
                "Chất liệu da bò cực bền, đã được kiểm chứng theo năm tháng. Chốt ngay, chỉ 145 nghìn.",
                res.getScenes().get(0).getVoiceoverText()
        );
        assertTrue(res.getScenes().get(0).getVisualPrompt().contains(
                "Say: \"Chất liệu da bò cực bền, đã được kiểm chứng theo năm tháng. Chốt ngay, chỉ 145 nghìn.\""
        ));
    }
}
