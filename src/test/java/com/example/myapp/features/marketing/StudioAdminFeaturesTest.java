package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.gateway.*;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.generator.JobMediaService;
import com.example.myapp.features.marketing.dto.AdminMarketingFeaturesDtos.*;
import com.example.myapp.features.marketing.dto.BannerRunRequest;
import com.example.myapp.features.music.MusicTrackRepository;
import com.example.myapp.features.sales.AdminSalesController;
import com.example.myapp.features.sales.AdminSalesService;
import com.example.myapp.features.sales.SalesStoryboardRepository;
import com.example.myapp.features.sales.dto.AdminSalesDtos.*;
import com.example.myapp.features.script.ScriptConfig;
import com.example.myapp.features.script.ScriptConfigRepository;
import com.example.myapp.features.script.ScriptLlmClient;
import com.example.myapp.features.voice.AiVoiceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class StudioAdminFeaturesTest {

    @Test
    void marketingLlmHelper_resolvesPerFeatureGatewayModelsAndEnforcesMaintenance() {
        ScriptConfigRepository scriptRepo = mock(ScriptConfigRepository.class);
        ScriptLlmClient llmClient = mock(ScriptLlmClient.class);
        MarketingConfigService cfgService = mock(MarketingConfigService.class);

        when(scriptRepo.findByConfigKey(ScriptConfig.DEFAULT_KEY)).thenReturn(Optional.of(
                ScriptConfig.builder().configKey("DEFAULT").modelId("fallback-script-model").isActive(true).build()
        ));

        MarketingFeatureConfig cfg = MarketingFeatureConfig.builder()
                .bannerLlmModelId("banner-llm-1")
                .bannerLlmTemperature(0.55)
                .bannerIsActive(true)
                .threadLlmModelId("") // inherits fallback-script-model
                .threadIsActive(true)
                .salesLlmModelId("sales-llm-2")
                .salesIsActive(true)
                .facelessLlmModelId("faceless-llm-3")
                .facelessIsActive(false)
                .build();
        when(cfgService.getOrCreateConfig()).thenReturn(cfg);

        MarketingLlmHelper helper = new MarketingLlmHelper(scriptRepo, llmClient, cfgService);

        ScriptConfig bannerCfg = helper.getBannerLlmConfig(2048);
        assertEquals("banner-llm-1", bannerCfg.getModelId());
        assertEquals(0.55, bannerCfg.getTemperature());

        ScriptConfig threadCfg = helper.getThreadLlmConfig(2048);
        assertEquals("fallback-script-model", threadCfg.getModelId());

        ScriptConfig salesCfg = helper.getSalesLlmConfig(4096);
        assertEquals("sales-llm-2", salesCfg.getModelId());

        // Faceless maintenance enabled -> throws cleanly
        assertThrows(IllegalStateException.class, () -> helper.getFacelessLlmConfig(2048));
    }

    @Test
    void threadAndBannerServices_respectAdminFlagsAndFallbacks() {
        MarketingConfigService cfgService = mock(MarketingConfigService.class);
        WorkspaceRunService runService = mock(WorkspaceRunService.class);
        MarketingLlmHelper llmHelper = mock(MarketingLlmHelper.class);
        AiJobService aiJobService = mock(AiJobService.class);
        AiCapabilityRepository capRepo = mock(AiCapabilityRepository.class);

        MarketingFeatureConfig cfg = MarketingFeatureConfig.builder()
                .bannerIsActive(false)
                .threadIsActive(true)
                .threadImportEnabled(false)
                .threadSpeechNormLlmEnabled(false)
                .build();
        when(cfgService.getOrCreateConfig()).thenReturn(cfg);

        BannerAdService bannerService = new BannerAdService(cfgService, runService, llmHelper, aiJobService, capRepo);
        User user = User.builder().id(1L).email("u@example.com").build();
        BannerRunRequest banReq = new BannerRunRequest();
        banReq.setProduct("Laptop");
        banReq.setBrand("LeoNix");
        IllegalArgumentException banEx = assertThrows(
                IllegalArgumentException.class,
                () -> bannerService.startBannerBriefRun(user, banReq)
        );
        assertTrue(banEx.getMessage().contains("bảo trì"));

        ThreadImportService threadService = new ThreadImportService(
                new RestTemplate(),
                mock(JobMediaService.class),
                cfgService,
                runService,
                llmHelper,
                mock(FfmpegMediaService.class)
        );

        IllegalArgumentException importEx = assertThrows(
                IllegalArgumentException.class,
                () -> threadService.importPublicThread("https://www.threads.net/@zuck")
        );
        assertTrue(importEx.getMessage().contains("nhập link Threads"));

        // Bypass check works for Admin test scraper
        assertThrows(IllegalArgumentException.class,
                () -> threadService.importPublicThread("https://not-threads.example.com/@x", true));

        // Speech normalization skips LLM cleanly when threadSpeechNormLlmEnabled is false
        List<String> normalized = threadService.normalizeSpeechTexts(List.of("Check https://spam.com   ngay nhé!"));
        assertEquals(List.of("Check ngay nhé!"), normalized);
        verify(llmHelper, never()).completeThread(anyString(), anyString(), anyString(), anyString(), anyInt());
    }

    @Test
    void adminSalesAndMarketingControllers_enforceAdminRoleAndSaveConfigs() {
        AuthService authService = mock(AuthService.class);
        MarketingConfigService cfgService = mock(MarketingConfigService.class);
        WorkspaceRunService runService = mock(WorkspaceRunService.class);
        MarketingWorkspaceDraftRepository draftRepo = mock(MarketingWorkspaceDraftRepository.class);
        MarketingMediaService mediaService = mock(MarketingMediaService.class);
        ThreadImportService threadService = mock(ThreadImportService.class);
        FfmpegMediaService ffmpegService = mock(FfmpegMediaService.class);
        AiModelRepository modelRepo = mock(AiModelRepository.class);
        AiUpstreamEndpointRepository upstreamRepo = mock(AiUpstreamEndpointRepository.class);
        ScriptConfigRepository scriptRepo = mock(ScriptConfigRepository.class);
        ScriptLlmClient llmClient = mock(ScriptLlmClient.class);
        MarketingLlmHelper llmHelper = mock(MarketingLlmHelper.class);
        AiVoiceRepository voiceRepo = mock(AiVoiceRepository.class);
        MusicTrackRepository musicRepo = mock(MusicTrackRepository.class);
        SalesStoryboardRepository storyboardRepo = mock(SalesStoryboardRepository.class);

        GatewayModelLookupHelper gatewayHelper = new GatewayModelLookupHelper(
                modelRepo, upstreamRepo, scriptRepo, llmClient);

        AdminSalesService salesAdminSvc = new AdminSalesService(
                cfgService, gatewayHelper, storyboardRepo, modelRepo, llmClient);
        AdminSalesController salesController = new AdminSalesController(authService, salesAdminSvc);

        AdminMarketingFeaturesService marketingAdminSvc = new AdminMarketingFeaturesService(
                cfgService, gatewayHelper, runService, draftRepo, mediaService, threadService,
                ffmpegService, modelRepo, llmClient, llmHelper, voiceRepo, musicRepo);
        AdminMarketingFeaturesController marketingController = new AdminMarketingFeaturesController(
                authService, marketingAdminSvc);

        // Non-admin blocked
        User regularUser = User.builder().id(5L).email("user@example.com").role("USER").build();
        when(authService.getCurrentUser()).thenReturn(regularUser);

        assertEquals(HttpStatus.FORBIDDEN, salesController.getConfig().getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, marketingController.getBannerConfig().getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, marketingController.getThreadConfig().getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, marketingController.getFacelessConfig().getStatusCode());

        // Admin allowed
        User admin = User.builder().id(1L).email("admin@example.com").role("ADMIN").build();
        when(authService.getCurrentUser()).thenReturn(admin);

        AiModel llmModel = AiModel.builder()
                .id("gemini-2.5-flash")
                .name("Gemini 2.5 Flash")
                .provider("Google")
                .serviceType("SCRIPT")
                .isActive(true)
                .isMaintenance(false)
                .build();
        when(modelRepo.findById("gemini-2.5-flash")).thenReturn(Optional.of(llmModel));
        when(modelRepo.findById("grok-imagine-video")).thenReturn(Optional.of(
                AiModel.builder().id("grok-imagine-video").name("Grok Video").serviceType("VIDEO").isActive(true).build()
        ));

        MarketingFeatureConfig savedCfg = MarketingFeatureConfig.builder()
                .salesLlmModelId("gemini-2.5-flash")
                .salesDefaultVideoModelId("grok-imagine-video")
                .salesVoiceModelId("elevenlabs-multilingual-v2")
                .salesMaxScenes(3)
                .salesIsActive(true)
                .bannerLlmModelId("gemini-2.5-flash")
                .bannerBriefCost(new BigDecimal("350.00"))
                .bannerIsActive(true)
                .threadLlmModelId("gemini-2.5-flash")
                .threadCaptionCost(new BigDecimal("199.00"))
                .threadImportEnabled(true)
                .threadIsActive(true)
                .facelessMaxScriptChars(6000)
                .facelessSegmentMaxChars(180)
                .facelessServerRenderEnabled(false)
                .facelessIsActive(true)
                .build();

        when(cfgService.resolvePexelsApiKey()).thenReturn("");
        when(cfgService.updateSalesConfig(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(savedCfg);
        when(cfgService.updateBannerConfig(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(savedCfg);

        var salesResp = salesController.updateConfig(AdminSalesConfigRequest.builder()
                .modelId("gemini-2.5-flash")
                .defaultVideoModelId("grok-imagine-video")
                .maxScenes(3)
                .isActive(true)
                .build());
        assertEquals(HttpStatus.OK, salesResp.getStatusCode());
        assertEquals("gemini-2.5-flash", salesResp.getBody().getData().getModelId());
        assertEquals(3, salesResp.getBody().getData().getMaxScenes());

        var bannerResp = marketingController.updateBannerConfig(AdminBannerConfigRequest.builder()
                .modelId("gemini-2.5-flash")
                .briefCost(new BigDecimal("350.00"))
                .isActive(true)
                .build());
        assertEquals(HttpStatus.OK, bannerResp.getStatusCode());
        assertEquals(0, new BigDecimal("350.00").compareTo(bannerResp.getBody().getData().getBriefCost()));
    }
}
