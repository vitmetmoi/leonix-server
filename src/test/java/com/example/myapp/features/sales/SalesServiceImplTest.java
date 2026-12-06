package com.example.myapp.features.sales;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.gateway.AiGatewayService;
import com.example.myapp.features.gateway.AiModel;
import com.example.myapp.features.gateway.AiModelRepository;
import com.example.myapp.features.generator.AiJobRepository;
import com.example.myapp.features.generator.AiJobService;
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
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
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
}
