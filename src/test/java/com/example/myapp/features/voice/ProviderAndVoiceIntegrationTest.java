package com.example.myapp.features.voice;

import com.example.myapp.config.OutboundUrlValidator;
import com.example.myapp.features.admin.AdminService;
import com.example.myapp.features.admin.dto.AdminBulkUpdateProvidersRequest;
import com.example.myapp.features.admin.dto.AdminModelRequest;
import com.example.myapp.features.admin.dto.AdminModelResponse;
import com.example.myapp.features.admin.dto.AdminProviderRequest;
import com.example.myapp.features.admin.dto.AdminProviderResponse;
import com.example.myapp.features.gateway.AiModel;
import com.example.myapp.features.gateway.AiModelRepository;
import com.example.myapp.features.gateway.AiProvider;
import com.example.myapp.features.gateway.AiProviderRepository;
import com.example.myapp.features.voice.dto.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProviderAndVoiceIntegrationTest {

    @Autowired
    private AdminService adminService;

    @Autowired
    private AiProviderRepository aiProviderRepository;

    @Autowired
    private AiModelRepository aiModelRepository;

    @Autowired
    private AiVoiceRepository aiVoiceRepository;

    @Autowired
    private VoiceService voiceService;

    @Autowired
    private OutboundUrlValidator outboundUrlValidator;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void providerSlugCanBeRenamedAndRelationsFollowNewSlug() {
        adminService.saveProvider(AdminProviderRequest.builder()
                .id("rename-source")
                .name("Rename Source")
                .serviceTypes("VOICE,IMAGE")
                .isActive(true)
                .build());

        AdminModelResponse model = adminService.saveModel(AdminModelRequest.builder()
                .id("rename-source/model")
                .name("Rename Model")
                .provider("rename-source")
                .serviceType("IMAGE")
                .isActive(true)
                .build());
        assertEquals("rename-source", model.getProvider());

        AdminProviderResponse renamed = adminService.renameAndSaveProvider("rename-source", AdminProviderRequest.builder()
                .id("renamed-provider")
                .name("Renamed Provider")
                .serviceTypes("VOICE,IMAGE")
                .isActive(true)
                .build());

        assertEquals("renamed-provider", renamed.getId());
        assertTrue(aiProviderRepository.findById("rename-source").isEmpty());
        assertTrue(aiProviderRepository.findById("renamed-provider").isPresent());
        assertEquals("renamed-provider", aiModelRepository.findById("rename-source/model").orElseThrow()
                .getAiProvider().getId());
    }

    @Test
    void providerCrudAndVoiceBulkSyncMergeIntoCatalogAndModelFk() throws Exception {
        // 1. Create custom Voice Provider with custom speed/pitch param names
        AdminProviderResponse createdProvider = adminService.saveProvider(AdminProviderRequest.builder()
                .id("custom-tts")
                .name("Custom Studio TTS")
                .subtitle("Siêu thực · Pitch tuỳ chỉnh")
                .avatarUrl("https://cdn.example.com/custom-tts-avatar.png")
                .serviceTypes("VOICE")
                .isFree(false)
                .isActive(true)
                .displayOrder(15)
                .speedMin(0.6)
                .speedMax(1.8)
                .speedDefault(1.05)
                .speedStep(0.05)
                .speedParamName("speaking_rate")
                .supportsPitch(true)
                .pitchMin(-10)
                .pitchMax(10)
                .pitchDefault(1)
                .pitchStep(1)
                .pitchParamName("semitones")
                .supportsEmotions(true)
                .emotions(List.of("None", "Happy", "Calm"))
                .build());

        assertEquals("custom-tts", createdProvider.getId());
        assertEquals("https://cdn.example.com/custom-tts-avatar.png", createdProvider.getAvatarUrl());
        assertEquals("speaking_rate", createdProvider.getSpeedParamName());
        assertEquals("semitones", createdProvider.getPitchParamName());

        // 2. Attach real active VOICE AiModel using provider FK
        AdminModelResponse modelResp = adminService.saveModel(AdminModelRequest.builder()
                .id("custom-tts/neural-pro")
                .name("Neural Pro")
                .provider("custom-tts")
                .serviceType("VOICE")
                .avatarUrl("https://cdn.example.com/neural-pro.png")
                .isActive(true)
                .build());
        assertEquals("custom-tts", modelResp.getProvider());
        assertEquals("Custom Studio TTS", modelResp.getProviderName());

        AiModel persistedModel = aiModelRepository.findById("custom-tts/neural-pro").orElseThrow();
        assertNotNull(persistedModel.getAiProvider());
        assertEquals("custom-tts", persistedModel.getAiProvider().getId());

        // 3. Cannot delete provider while model references it
        assertThrows(IllegalStateException.class, () -> adminService.deleteProvider("custom-tts"));

        // 4. Bulk Upsert + Sync Endpoint Merge into created provider
        RestTemplate mockRt = new RestTemplate();
        AdminVoiceService adminVoiceSvc = new AdminVoiceService(
                aiProviderRepository, aiVoiceRepository, mockRt, new ObjectMapper(), outboundUrlValidator);

        AdminBulkVoicesResponse bulkRes = adminVoiceSvc.bulkVoices("custom-tts", AdminBulkVoicesRequest.builder()
                .action("UPSERT")
                .items(List.of(
                        AdminSaveVoiceRequest.builder()
                                .voiceId("linh_01").name("Linh Chi").language("vi").gender("Female")
                                .previewUrl("https://cdn.example.com/linh.mp3")
                                .previewImageUrl("https://cdn.example.com/linh.webp")
                                .isActive(true).isDefault(true).build(),
                        AdminSaveVoiceRequest.builder()
                                .voiceId("hai_02").name("Hải Đăng").language("vi").gender("Male")
                                .previewUrl("https://cdn.example.com/hai.jpg")
                                .isActive(true).build()
                ))
                .build());
        assertEquals(2, bulkRes.getCreated());

        MockRestServiceServer mockServer = MockRestServiceServer.createServer(mockRt);
        mockServer.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo("https://voices.example.com/api/list?provider=custom-tts"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.method(HttpMethod.GET))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess("""
                        {
                          "voices": [
                            { "voice_id": "linh_01", "name": "Linh Chi Updated", "preview_url": "https://cdn.example.com/linh2.mp3", "avatar_url": "https://cdn.example.com/linh2.png" },
                            { "voice_id": "minh_03", "name": "Minh Quân", "language": "vi", "gender": "Male", "preview_url": "https://cdn.example.com/minh.mp3" }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        AdminSyncVoicesResponse syncRes = adminVoiceSvc.syncVoicesFromEndpoint("custom-tts", AdminSyncVoicesRequest.builder()
                .endpointUrl("https://voices.example.com/api/list")
                .httpMethod("GET")
                .apiKey("test-key")
                .build());
        mockServer.verify();
        assertEquals(2, syncRes.getFetchedCount());
        assertEquals(1, syncRes.getCreatedCount());
        assertEquals(1, syncRes.getUpdatedCount());

        // 5. Public studio voice catalog reflects live active provider, real DB model & merged voices!
        VoiceCatalogDto catalog = voiceService.getCatalog();
        VoiceCatalogDto.ProviderDto customCat = catalog.getProviders().stream()
                .filter(p -> "custom-tts".equals(p.getId()))
                .findFirst()
                .orElseThrow();

        assertEquals(1, customCat.getModels().size());
        assertEquals("https://cdn.example.com/custom-tts-avatar.png", customCat.getAvatarUrl());
        assertEquals("https://cdn.example.com/custom-tts-avatar.png", modelResp.getProviderAvatarUrl());
        assertEquals("custom-tts/neural-pro", customCat.getModels().get(0).getId());
        assertEquals("https://cdn.example.com/neural-pro.png", customCat.getModels().get(0).getAvatarUrl());
        assertEquals("speaking_rate", customCat.getSpeedParamName());
        assertEquals("semitones", customCat.getPitchParamName());
        assertEquals(3, customCat.getVoices().size());
        // hai_02 used .jpg preview_url -> automatically populated previewImageUrl too
        VoiceCatalogDto.VoicePresetDto hai = customCat.getVoices().stream()
                .filter(v -> "hai_02".equals(v.getId())).findFirst().orElseThrow();
        assertEquals("https://cdn.example.com/hai.jpg", hai.getPreviewImageUrl());

        AiProvider reloadedProv = aiProviderRepository.findById("custom-tts").orElseThrow();
        assertEquals("https://voices.example.com/api/list", reloadedProv.getVoiceSyncUrl());

        // 6. Bulk update provider feature image (avatarUrl)
        int bulkProviders = adminService.bulkUpdateProviders(AdminBulkUpdateProvidersRequest.builder()
                .providerIds(List.of("custom-tts"))
                .avatarUrl("https://cdn.example.com/custom-tts-v2.png")
                .build());
        assertEquals(1, bulkProviders);
        assertEquals("https://cdn.example.com/custom-tts-v2.png",
                aiProviderRepository.findById("custom-tts").orElseThrow().getEffectiveAvatarUrl());

        // 7. Public /studio/voice/catalog endpoint must be accessible without authentication (no 403)
        mockMvc.perform(get("/studio/voice/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ready").value(true))
                .andExpect(jsonPath("$.data.providers").isArray())
                .andExpect(jsonPath("$.data.providers[?(@.id=='custom-tts')].avatarUrl")
                        .value("https://cdn.example.com/custom-tts-v2.png"));
    }
}
