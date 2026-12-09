package com.example.myapp.features.voice;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.gateway.*;
import com.example.myapp.features.generator.AiJobPollingScheduler;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.marketing.MarketingConfigService;
import com.example.myapp.features.marketing.MarketingFeatureConfig;
import com.example.myapp.features.marketing.MarketingLlmHelper;
import com.example.myapp.features.script.ScriptLlmClient;
import com.example.myapp.features.voice.dto.*;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class VoiceFeaturesTest {

    @Test
    void voiceService_catalogUsesOnlyActiveProvidersAndRealActiveModelsWithoutFakeFallbacks() {
        AiProvider pEleven = AiProvider.builder()
                .id("elevenlabs").name("ElevenLabs").serviceTypes("VOICE").isActive(true)
                .speedMin(0.7).speedMax(1.2).speedDefault(1.0).supportsPitch(false)
                .supportsEmotions(true).emotionsJson("[\"None\",\"Happy\",\"Whisper\"]")
                .build();
        AiProvider pMinimax = AiProvider.builder()
                .id("minimax").name("MiniMax").serviceTypes("VOICE").isActive(true)
                .speedMin(0.5).speedMax(2.0).speedDefault(1.0).supportsPitch(true)
                .build();
        AiProviderRepository providerRepo = mock(AiProviderRepository.class);
        when(providerRepo.findByIsActiveTrueOrderByDisplayOrderAscNameAsc()).thenReturn(List.of(pEleven, pMinimax));

        AiModel activeEleven = AiModel.builder()
                .id("eleven_v3").name("Eleven v3").aiProvider(pEleven).serviceType("VOICE")
                .avatarUrl("https://cdn.example.com/v3-preview.webp")
                .isActive(true).build();
        AiModelRepository modelRepo = mock(AiModelRepository.class);
        when(modelRepo.findByServiceTypeAndIsActiveTrueOrderByDisplayOrderAsc("VOICE"))
                .thenReturn(List.of(activeEleven));

        AiVoice storedVoice = AiVoice.builder()
                .id(10L).aiProvider(pEleven).voiceId("v_1").name("Aria")
                .previewUrl("https://cdn.example.com/aria.mp3")
                .previewImageUrl("https://cdn.example.com/aria.png")
                .isActive(true).build();
        AiVoiceRepository voiceRepo = mock(AiVoiceRepository.class);
        when(voiceRepo.findByAiProviderIdAndIsActiveTrueOrderBySortOrderAscIdAsc("elevenlabs"))
                .thenReturn(List.of(storedVoice));
        when(voiceRepo.findByAiProviderIdAndIsActiveTrueOrderBySortOrderAscIdAsc("minimax"))
                .thenReturn(List.of());

        VoiceService service = new VoiceService(
                modelRepo, providerRepo, voiceRepo,
                mock(AiCapabilityRepository.class),
                mock(AiModelPricingRepository.class),
                mock(AiUpstreamEndpointRepository.class),
                mock(AiJobService.class),
                mock(AiJobPollingScheduler.class),
                mock(FfmpegMediaService.class),
                mock(WalletService.class),
                new RestTemplate(),
                new ObjectMapper(),
                mock(MarketingConfigService.class),
                mock(MarketingLlmHelper.class)
        );

        VoiceCatalogDto catalog = service.getCatalog();
        assertTrue(catalog.isReady());
        assertEquals(2, catalog.getProviders().size());

        VoiceCatalogDto.ProviderDto eleven = catalog.getProviders().get(0);
        assertEquals(1, eleven.getModels().size());
        assertEquals("eleven_v3", eleven.getModels().get(0).getId());
        assertEquals("https://cdn.example.com/v3-preview.webp", eleven.getModels().get(0).getPreviewUrl());
        assertEquals(0.7, eleven.getSpeedMin());
        assertEquals(1.2, eleven.getSpeedMax());
        assertFalse(eleven.isSupportsPitch());
        assertEquals("https://cdn.example.com/aria.png", eleven.getVoices().get(0).getPreviewImageUrl());

        // MiniMax has NO active DB models -> 0 models returned (no fabricated defaults)
        VoiceCatalogDto.ProviderDto minimax = catalog.getProviders().get(1);
        assertTrue(minimax.getModels().isEmpty());
        assertTrue(minimax.isSupportsPitch());
    }

    @Test
    void voiceService_calculatesPaidAndSrtQuotesCorrectlyAndFetchesUpstreamFallback() {
        AiModelRepository modelRepo = mock(AiModelRepository.class);
        AiProviderRepository providerRepo = mock(AiProviderRepository.class);
        AiVoiceRepository voiceRepo = mock(AiVoiceRepository.class);
        AiCapabilityRepository capRepo = mock(AiCapabilityRepository.class);
        AiModelPricingRepository pricingRepo = mock(AiModelPricingRepository.class);
        AiUpstreamEndpointRepository endpointRepo = mock(AiUpstreamEndpointRepository.class);
        WalletService walletService = mock(WalletService.class);

        when(providerRepo.findById("leonix-free")).thenReturn(Optional.of(
                AiProvider.builder().id("leonix-free").name("LeoNix Free").isFree(true).build()));
        when(providerRepo.findById("elevenlabs")).thenReturn(Optional.of(
                AiProvider.builder().id("elevenlabs").name("ElevenLabs").isFree(false).build()));
        when(pricingRepo.findByModelId("elevenlabs/multilingual-v2")).thenReturn(List.of(
                AiModelPricing.builder().priceUnit("PER_1K_CHARS").sellPrice(new BigDecimal("1000.00")).build()
        ));
        when(walletService.getOrCreateWallet(any(User.class)))
                .thenReturn(Wallet.builder().balance(new BigDecimal("500.00")).reserved(BigDecimal.ZERO).build());
        when(voiceRepo.findByAiProviderIdAndIsActiveTrueOrderBySortOrderAscIdAsc(anyString()))
                .thenReturn(List.of());

        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer mockServer = MockRestServiceServer.createServer(restTemplate);
        AiDispatchGroup dg = AiDispatchGroup.builder().id(9L).groupCode("dg-jenca-voice").name("Jenca Voice").build();
        AiModel voiceModel = AiModel.builder().id("elevenlabs/multilingual-v2").name("ElevenLabs v2").provider("elevenlabs").serviceType("VOICE").isActive(true).build();
        AiCapability cap = AiCapability.builder().id(12L).model(voiceModel).capabilityCode("tts").dispatchGroup(dg).isActive(true).build();
        AiUpstreamEndpoint ep = AiUpstreamEndpoint.builder()
                .id(31L).dispatchGroup(dg).name("Jenca Voice Node")
                .endpointUrl("https://api.jencastudio.com/v1/voice/tts")
                .pollingUrlTemplate("https://api.jencastudio.com/v1/voice/tts/{task_id}")
                .apiKeyEncrypted("jenca_sk_test").isActive(true).build();
        when(modelRepo.findByServiceTypeAndIsActiveTrueOrderByDisplayOrderAsc("VOICE")).thenReturn(List.of(voiceModel));
        when(capRepo.findByModelIdAndIsActiveTrue("elevenlabs/multilingual-v2")).thenReturn(List.of(cap));
        when(endpointRepo.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(9L)).thenReturn(List.of(ep));

        mockServer.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo(
                        "https://api.jencastudio.com/v1/voice/voices?provider=elevenlabs&all=0&page=0&page_size=20&search=mai"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.method(HttpMethod.GET))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header("Authorization", "Bearer jenca_sk_test"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess("""
                        {
                          "provider": "elevenlabs",
                          "voices": [
                            { "voice_id": "VOICE_MAI_01", "name": "Mai Phương", "language": "vi", "gender": "Female", "category": "Narration", "preview_url": "https://cdn.example.com/mai.png" }
                          ],
                          "hasMore": false,
                          "total": 1,
                          "page": 0,
                          "pageSize": 20
                        }
                        """, MediaType.APPLICATION_JSON));

        VoiceService service = new VoiceService(
                modelRepo, providerRepo, voiceRepo, capRepo, pricingRepo, endpointRepo,
                mock(AiJobService.class), mock(AiJobPollingScheduler.class), mock(FfmpegMediaService.class),
                walletService, restTemplate, new ObjectMapper(),
                mock(MarketingConfigService.class), mock(MarketingLlmHelper.class)
        );

        String srtInput = """
                1
                00:00:00,000 --> 00:00:02,500
                Hello!

                2
                00:00:02,500 --> 00:00:04,500
                World
                """;
        VoiceQuoteResponse srtQuote = service.calculateQuote(User.builder().id(1L).build(), VoiceQuoteRequest.builder()
                .provider("elevenlabs")
                .modelId("eleven_flash_v2_5")
                .exportSrt(true)
                .segments(List.of(srtInput))
                .build());
        assertTrue(srtQuote.isInputWasSrt());
        assertFalse(srtQuote.isIncludesCaptionsSurcharge());
        assertEquals(12, srtQuote.getTotalCharacters());
        assertEquals(new BigDecimal("6.00"), srtQuote.getTotalCredits());

        VoiceCatalogDto.VoiceListResponse resp = service.listVoices("elevenlabs", false, 0, 20, "mai");
        mockServer.verify();
        assertEquals("upstream", resp.getSource());
        assertEquals(1, resp.getVoices().size());
        assertEquals("https://cdn.example.com/mai.png", resp.getVoices().get(0).getPreviewImageUrl());
    }

    @Test
    void voiceService_enhanceEmotionsReservesAndSettlesCredits() throws Exception {
        MarketingConfigService cfgService = mock(MarketingConfigService.class);
        MarketingLlmHelper llmHelper = mock(MarketingLlmHelper.class);
        WalletService walletService = mock(WalletService.class);
        when(cfgService.getOrCreateConfig()).thenReturn(MarketingFeatureConfig.builder()
                .configKey("default").voiceEmotionCost(new BigDecimal("99.00")).build());
        when(walletService.getOrCreateWallet(any(User.class)))
                .thenReturn(Wallet.builder().balance(new BigDecimal("401.00")).reserved(BigDecimal.ZERO).build());
        when(llmHelper.complete(anyString(), anyString(), anyString(), anyString(), anyInt()))
                .thenReturn(new ScriptLlmClient.RawCompletionResult("{}", List.of(), "mock-model", null, null));
        when(llmHelper.parseJsonResult(anyString()))
                .thenReturn(new ObjectMapper().readTree("{\"enhancedText\":\"[excited] Xin chào!\"}"));

        VoiceService service = new VoiceService(
                mock(AiModelRepository.class), mock(AiProviderRepository.class), mock(AiVoiceRepository.class),
                mock(AiCapabilityRepository.class), mock(AiModelPricingRepository.class), mock(AiUpstreamEndpointRepository.class),
                mock(AiJobService.class), mock(AiJobPollingScheduler.class), mock(FfmpegMediaService.class),
                walletService, new RestTemplate(), new ObjectMapper(), cfgService, llmHelper
        );

        User user = User.builder().id(7L).email("u@test.com").build();
        VoiceEnhanceEmotionsResponse resp = service.enhanceEmotions(user, VoiceEnhanceEmotionsRequest.builder()
                .text("Xin chào!").provider("elevenlabs").modelId("eleven_v3").language("vi").build());

        assertEquals("[excited] Xin chào!", resp.getEnhancedText());
        assertEquals(new BigDecimal("99.00"), resp.getCostCredits());
        verify(walletService, times(1)).reserveCredits(eq(user), eq(new BigDecimal("99.00")), anyString());
        verify(walletService, times(1)).settleCredits(eq(user), eq(new BigDecimal("99.00")), anyString());
    }

    @Test
    void elevenLabsModelAliasesAndLanguageSupportValidationWork() {
        assertEquals("eleven_v3", VoiceModelHelper.resolveUpstreamVoiceModelId("elevenlabs/eleven-v3", "elevenlabs"));
        assertEquals("eleven_v3", VoiceModelHelper.resolveUpstreamVoiceModelId("elevenlabs/v3", "elevenlabs"));
        assertEquals("eleven_flash_v2_5", VoiceModelHelper.resolveUpstreamVoiceModelId("elevenlabs/flash-v2.5", "elevenlabs"));
        assertEquals("eleven_multilingual_v2", VoiceModelHelper.resolveUpstreamVoiceModelId("elevenlabs/multilingual-v2", "elevenlabs"));

        assertFalse(VoiceModelHelper.isLanguageSupported("elevenlabs/multilingual-v2", "elevenlabs", "vi"));
        assertTrue(VoiceModelHelper.isLanguageSupported("elevenlabs/multilingual-v2", "elevenlabs", "en"));
        assertTrue(VoiceModelHelper.isLanguageSupported("elevenlabs/eleven-v3", "elevenlabs", "vi"));
        assertTrue(VoiceModelHelper.isLanguageSupported("elevenlabs/flash-v2.5", "elevenlabs", "vi"));

        VoiceService service = new VoiceService(
                mock(AiModelRepository.class), mock(AiProviderRepository.class), mock(AiVoiceRepository.class),
                mock(AiCapabilityRepository.class), mock(AiModelPricingRepository.class), mock(AiUpstreamEndpointRepository.class),
                mock(AiJobService.class), mock(AiJobPollingScheduler.class), mock(FfmpegMediaService.class),
                mock(WalletService.class), new RestTemplate(), new ObjectMapper(),
                mock(MarketingConfigService.class), mock(MarketingLlmHelper.class)
        );
        User user = User.builder().id(8L).email("v@test.com").build();
        assertThrows(IllegalArgumentException.class, () -> service.synthesize(user, VoiceSynthesizeRequest.builder()
                .provider("elevenlabs")
                .modelId("elevenlabs/multilingual-v2")
                .voiceId("DjY392W4TymVhSsT96jM")
                .languageCode("vi")
                .text("Xin chào!")
                .build()));
    }
}
