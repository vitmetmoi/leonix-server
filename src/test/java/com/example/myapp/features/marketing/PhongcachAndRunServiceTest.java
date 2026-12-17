package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.auth.UserRepository;
import com.example.myapp.features.gateway.AiCapability;
import com.example.myapp.features.gateway.AiDispatchGroup;
import com.example.myapp.features.gateway.AiModel;
import com.example.myapp.features.gateway.AiModelRepository;
import com.example.myapp.features.gateway.AiUpstreamEndpoint;
import com.example.myapp.features.gateway.AiUpstreamEndpointRepository;
import com.example.myapp.features.marketing.dto.AdminPhongcachDtos.*;
import com.example.myapp.features.marketing.dto.PhongcachActionDtos.*;
import com.example.myapp.features.marketing.dto.StyleSceneDto;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.features.requestaudit.RequestAuditService;
import com.example.myapp.features.script.ScriptConfig;
import com.example.myapp.features.script.ScriptConfigRepository;
import com.example.myapp.features.script.ScriptLlmClient;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PhongcachAndRunServiceTest {

    private static PlatformTransactionManager noopTxManager() {
        return new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(org.springframework.transaction.TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {}

            @Override
            public void rollback(TransactionStatus status) {}
        };
    }

    @Test
    void styleSceneValidator_unwrapsJsonWrappedHtmlCleanly() {
        StyleSceneValidator validator = new StyleSceneValidator();
        String jsonWrapped = """
                {
                  "html": "<!DOCTYPE html><html><head><link rel=\\"stylesheet\\" href=\\"/scene-runtime/fonts.css\\" /><script src=\\"/scene-runtime/scene.js\\"></script></head><body><div id=\\"root\\" data-duration=\\"8\\" data-width=\\"1080\\" data-height=\\"1920\\"></div><script>window.VideoScene.define({ duration: 8, fps: 30, render(t) {} });</script></body></html>"
                }
                """;
        String cleaned = validator.stripCodeFencesAndEnsureRuntime(jsonWrapped, 8);
        assertTrue(cleaned.startsWith("<!DOCTYPE html>"), () -> "Unexpected cleaned HTML: [" + cleaned + "]");
        StyleSceneValidator.ValidationResult res = validator.validate(cleaned);
        assertTrue(res.valid(), () -> "Expected valid unwrapped HTML, got: " + res.violations());
    }

    @Test
    void workspaceRunService_recoversOrphanedRunsOnStartupAndSupportsUserCancel() {
        WorkspaceRunRepository runRepo = mock(WorkspaceRunRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        WalletService walletService = mock(WalletService.class);
        RequestAuditService auditService = mock(RequestAuditService.class);

        User owner = User.builder().id(42L).email("creator@example.com").build();
        WorkspaceRun orphan = WorkspaceRun.builder()
                .id(1L)
                .runUuid("scn_orphan123")
                .user(owner)
                .kind("scene_write")
                .status("RUNNING")
                .stage("writing")
                .costCredits(new BigDecimal("50.00"))
                .refunded(false)
                .createdAt(LocalDateTime.now().minusMinutes(10))
                .updatedAt(LocalDateTime.now().minusMinutes(10))
                .build();

        when(runRepo.findByStatusIn(anyCollection())).thenReturn(List.of(orphan));
        when(runRepo.findByRunUuid("scn_orphan123")).thenReturn(Optional.of(orphan));
        when(userRepo.findById(42L)).thenReturn(Optional.of(owner));
        when(runRepo.transitionActiveRun(
                eq("scn_orphan123"), eq("FAILED"), eq("failed"), isNull(), anyString(), eq(true), any()))
                .thenReturn(1);

        WorkspaceRunService service = new WorkspaceRunService(
                runRepo, userRepo, walletService, auditService, noopTxManager());
        service.recoverOrphanedRunsOnStartup();

        verify(walletService, times(1)).refundCredits(owner, new BigDecimal("50.00"), "scn_orphan123");

        // User cancel on stale/active run also refunds cleanly once
        WorkspaceRun activeRun = WorkspaceRun.builder()
                .id(2L)
                .runUuid("scn_active456")
                .user(owner)
                .kind("scene_write")
                .status("RUNNING")
                .stage("writing")
                .costCredits(new BigDecimal("50.00"))
                .refunded(false)
                .build();
        WorkspaceRun cancelledView = WorkspaceRun.builder()
                .id(2L)
                .runUuid("scn_active456")
                .user(owner)
                .kind("scene_write")
                .status("CANCELLED")
                .stage("cancelled")
                .costCredits(new BigDecimal("50.00"))
                .refunded(true)
                .build();

        when(runRepo.findByRunUuidAndUserId("scn_active456", 42L))
                .thenReturn(Optional.of(activeRun), Optional.of(cancelledView));
        when(runRepo.findByRunUuid("scn_active456")).thenReturn(Optional.of(activeRun));
        when(runRepo.transitionActiveRun(
                eq("scn_active456"), eq("CANCELLED"), eq("cancelled"), isNull(), anyString(), eq(true), any()))
                .thenReturn(1);
        when(walletService.getOrCreateWallet(owner))
                .thenReturn(Wallet.builder().balance(new BigDecimal("500.00")).reserved(BigDecimal.ZERO).build());

        WorkspaceRunDto dto = service.cancelRunByUser(owner, "scn_active456");
        assertEquals("CANCELLED", dto.getStatus());
        assertTrue(Boolean.TRUE.equals(dto.getRefunded()));
        verify(walletService, times(1)).refundCredits(owner, new BigDecimal("50.00"), "scn_active456");
    }

    @Test
    void workspaceRunService_enforces30MinuteStaleTimeout() {
        WorkspaceRunRepository runRepo = mock(WorkspaceRunRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        WalletService walletService = mock(WalletService.class);
        RequestAuditService auditService = mock(RequestAuditService.class);

        User owner = User.builder().id(42L).email("creator@example.com").build();
        when(walletService.getOrCreateWallet(owner))
                .thenReturn(Wallet.builder().balance(new BigDecimal("500.00")).reserved(BigDecimal.ZERO).build());
        when(userRepo.findById(42L)).thenReturn(Optional.of(owner));

        // 10-minute-old RUNNING run must still remain RUNNING (below 30-minute threshold)
        WorkspaceRun tenMinRun = WorkspaceRun.builder()
                .id(10L)
                .runUuid("scn_10min")
                .user(owner)
                .kind("scene_write")
                .status("RUNNING")
                .stage("writing")
                .costCredits(new BigDecimal("50.00"))
                .refunded(false)
                .createdAt(LocalDateTime.now().minusMinutes(10))
                .updatedAt(LocalDateTime.now().minusMinutes(10))
                .build();
        when(runRepo.findByRunUuidAndUserId("scn_10min", 42L)).thenReturn(Optional.of(tenMinRun));

        WorkspaceRunService service = new WorkspaceRunService(
                runRepo, userRepo, walletService, auditService, noopTxManager());
        WorkspaceRunDto activeDto = service.getRun(owner, "scn_10min");
        assertEquals("RUNNING", activeDto.getStatus());
        verify(runRepo, never()).transitionActiveRun(eq("scn_10min"), any(), any(), any(), any(), anyBoolean(), any());

        // 31-minute-old RUNNING run triggers 30-minute auto-cancel & refund
        String expectedTimeoutMsg = "Quá thời gian xử lý (30 phút) — đã tự động hủy và hoàn tiền.";
        WorkspaceRun staleRun = WorkspaceRun.builder()
                .id(11L)
                .runUuid("scn_31min")
                .user(owner)
                .kind("scene_write")
                .status("RUNNING")
                .stage("writing")
                .costCredits(new BigDecimal("50.00"))
                .refunded(false)
                .createdAt(LocalDateTime.now().minusMinutes(31))
                .updatedAt(LocalDateTime.now().minusMinutes(31))
                .build();
        WorkspaceRun failedView = WorkspaceRun.builder()
                .id(11L)
                .runUuid("scn_31min")
                .user(owner)
                .kind("scene_write")
                .status("FAILED")
                .stage("failed")
                .errorMessage(expectedTimeoutMsg)
                .costCredits(new BigDecimal("50.00"))
                .refunded(true)
                .build();

        when(runRepo.findByRunUuidAndUserId("scn_31min", 42L))
                .thenReturn(Optional.of(staleRun), Optional.of(failedView));
        when(runRepo.findByRunUuid("scn_31min")).thenReturn(Optional.of(staleRun));
        when(runRepo.transitionActiveRun(
                eq("scn_31min"), eq("FAILED"), eq("failed"), isNull(), eq(expectedTimeoutMsg), eq(true), any()))
                .thenReturn(1);

        WorkspaceRunDto timedOutDto = service.getRun(owner, "scn_31min");
        assertEquals("FAILED", timedOutDto.getStatus());
        assertEquals(expectedTimeoutMsg, timedOutDto.getErrorMessage());
        verify(walletService, times(1)).refundCredits(owner, new BigDecimal("50.00"), "scn_31min");
    }

    @Test
    void marketingLlmHelper_prefersPhongcachGatewayModelAndRespectsMaintenance() {
        ScriptConfigRepository scriptRepo = mock(ScriptConfigRepository.class);
        ScriptLlmClient llmClient = mock(ScriptLlmClient.class);
        MarketingConfigService cfgService = mock(MarketingConfigService.class);

        MarketingFeatureConfig mCfg = MarketingFeatureConfig.builder()
                .phongcachModelId("gemini-2.5-pro")
                .phongcachTemperature(0.65)
                .phongcachMaxTokens(12288)
                .phongcachTimeoutMs(150000)
                .phongcachIsActive(true)
                .build();
        when(cfgService.getOrCreateConfig()).thenReturn(mCfg);

        MarketingLlmHelper helper = new MarketingLlmHelper(scriptRepo, llmClient, cfgService);
        ScriptConfig resolved = helper.getPhongcachLlmConfig(8192);
        assertEquals("gemini-2.5-pro", resolved.getModelId());
        assertEquals(0.65, resolved.getTemperature());
        assertEquals(12288, resolved.getMaxTokens());
        assertEquals(150000, resolved.getTimeoutMs());

        // When maintenance is enabled, throws clearly
        mCfg.setPhongcachIsActive(false);
        assertThrows(IllegalStateException.class, () -> helper.getPhongcachLlmConfig(8192));
    }

    @Test
    void adminPhongcachController_enforcesAdminRoleAndUpdatesGatewayModel() {
        AuthService authService = mock(AuthService.class);
        MarketingConfigService cfgService = mock(MarketingConfigService.class);
        WorkspaceRunService runService = mock(WorkspaceRunService.class);
        StyleSceneValidator validator = new StyleSceneValidator();
        AiModelRepository modelRepo = mock(AiModelRepository.class);
        AiUpstreamEndpointRepository upstreamRepo = mock(AiUpstreamEndpointRepository.class);
        ScriptConfigRepository scriptRepo = mock(ScriptConfigRepository.class);
        ScriptLlmClient llmClient = mock(ScriptLlmClient.class);

        AdminPhongcachService adminSvc = new AdminPhongcachService(
                cfgService, runService, validator, modelRepo, upstreamRepo, scriptRepo, llmClient);
        AdminPhongcachController controller = new AdminPhongcachController(authService, adminSvc);

        // Non-admin rejected
        when(authService.getCurrentUser()).thenReturn(User.builder().id(1L).role("USER").build());
        assertEquals(HttpStatus.FORBIDDEN, controller.getConfig().getStatusCode());

        // Admin loads & updates gateway model
        when(authService.getCurrentUser()).thenReturn(User.builder().id(2L).role("ADMIN").build());
        AiDispatchGroup dg = AiDispatchGroup.builder().id(9L).groupCode("dg-scene").name("Scene Cluster").build();
        AiModel model = AiModel.builder()
                .id("gemini-2.5-pro")
                .name("Gemini 2.5 Pro")
                .provider("google")
                .serviceType("SCRIPT")
                .isActive(true)
                .isMaintenance(false)
                .build();
        AiCapability cap = AiCapability.builder().id(1L).model(model).capabilityCode("script").dispatchGroup(dg).build();

        when(modelRepo.findById("gemini-2.5-pro")).thenReturn(Optional.of(model));
        when(llmClient.resolveCapabilityForScript(model)).thenReturn(cap);
        when(upstreamRepo.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(9L))
                .thenReturn(List.of(AiUpstreamEndpoint.builder().id(1L).isActive(true).build()));
        when(cfgService.updatePhongcachConfig(
                eq("gemini-2.5-pro"), eq(new BigDecimal("80.00")), eq(0.8), eq(8192), eq(120000), eq("Extra"), eq(true)))
                .thenReturn(MarketingFeatureConfig.builder()
                        .phongcachModelId("gemini-2.5-pro")
                        .phongcachSceneCost(new BigDecimal("80.00"))
                        .phongcachTemperature(0.8)
                        .phongcachMaxTokens(8192)
                        .phongcachTimeoutMs(120000)
                        .phongcachSystemPromptExtra("Extra")
                        .phongcachIsActive(true)
                        .build());

        var resp = controller.updateConfig(AdminPhongcachConfigRequest.builder()
                .modelId("gemini-2.5-pro")
                .costCredits(new BigDecimal("80.00"))
                .temperature(0.8)
                .maxTokens(8192)
                .timeoutMs(120000)
                .systemPromptExtra("Extra")
                .isActive(true)
                .build());

        assertEquals(HttpStatus.OK, resp.getStatusCode());
        AdminPhongcachConfigResponse body = resp.getBody().getData();
        assertEquals("gemini-2.5-pro", body.getModelId());
        assertEquals("Scene Cluster", body.getDispatchGroupName());
        assertEquals(1, body.getActiveUpstreamsCount());
        assertFalse(Boolean.TRUE.equals(body.getInheritedFromScripts()));
    }

    @Test
    void phongcachService_calculatesProportionalSegmentEditCost() {
        BigDecimal videoCost = new BigDecimal("50.00");
        assertEquals(new BigDecimal("10.00"),
                PhongcachService.calculateProportionalSegmentEditCost(videoCost, 5, 1));
        assertEquals(new BigDecimal("20.00"),
                PhongcachService.calculateProportionalSegmentEditCost(videoCost, 5, 2));
        assertEquals(new BigDecimal("33.33"),
                PhongcachService.calculateProportionalSegmentEditCost(new BigDecimal("100.00"), 3, 1));
        assertEquals(new BigDecimal("50.00"),
                PhongcachService.calculateProportionalSegmentEditCost(videoCost, 5, 5));
        assertEquals(new BigDecimal("50.00"),
                PhongcachService.calculateProportionalSegmentEditCost(videoCost, 5, 9));
        assertEquals(new BigDecimal("0.00"),
                PhongcachService.calculateProportionalSegmentEditCost(videoCost, 5, 0));
    }

    @Test
    void adminPhongcachController_managesCustomStylesAndBuiltinPrompts() {
        AuthService authService = mock(AuthService.class);
        MarketingConfigService cfgService = mock(MarketingConfigService.class);
        WorkspaceRunService runService = mock(WorkspaceRunService.class);
        StyleSceneValidator validator = new StyleSceneValidator();
        AiModelRepository modelRepo = mock(AiModelRepository.class);
        AiUpstreamEndpointRepository upstreamRepo = mock(AiUpstreamEndpointRepository.class);
        ScriptConfigRepository scriptRepo = mock(ScriptConfigRepository.class);
        ScriptLlmClient llmClient = mock(ScriptLlmClient.class);
        StyleTemplateRepository styleRepo = mock(StyleTemplateRepository.class);

        AdminPhongcachService adminSvc = new AdminPhongcachService(
                cfgService, runService, validator, modelRepo, upstreamRepo, scriptRepo, llmClient, styleRepo);
        AdminPhongcachController controller = new AdminPhongcachController(authService, adminSvc);

        when(authService.getCurrentUser()).thenReturn(User.builder().id(1L).role("USER").build());
        assertEquals(HttpStatus.FORBIDDEN, controller.listStyles(null, null).getStatusCode());

        when(authService.getCurrentUser()).thenReturn(User.builder().id(2L).role("ADMIN").build());

        // Create custom style with custom systemPrompt
        SaveStyleTemplateRequest createReq = SaveStyleTemplateRequest.builder()
                .styleCode("cyber-test")
                .name("Cyber Neon Test")
                .category("ads")
                .genre("Futuristic")
                .techniques(List.of("Shader", "HUD"))
                .systemPrompt("Use cyan volumetric neon and bold 3D depth.")
                .build();
        when(styleRepo.existsByStyleCode("cyber-test")).thenReturn(false);
        when(styleRepo.save(any(StyleTemplate.class))).thenAnswer(inv -> {
            StyleTemplate st = inv.getArgument(0);
            st.setId(999L);
            return st;
        });

        var createResp = controller.createStyle(createReq);
        assertEquals(HttpStatus.CREATED, createResp.getStatusCode());
        StyleTemplateDto created = createResp.getBody().getData();
        assertEquals("cyber-test", created.getId());
        assertFalse(Boolean.TRUE.equals(created.getIsBuiltin()));
        assertEquals("Use cyan volumetric neon and bold 3D depth.", created.getSystemPrompt());

        // Built-in styles cannot be deleted, only toggled inactive
        StyleTemplate builtin = StyleTemplate.builder()
                .id(1L)
                .styleCode("001")
                .name("Hố đen giả định")
                .category("faceless")
                .systemPrompt("Custom edited prompt")
                .isBuiltin(true)
                .isActive(true)
                .build();
        when(styleRepo.findByStyleCode("001")).thenReturn(Optional.of(builtin));
        assertThrows(IllegalArgumentException.class, () -> controller.deleteStyle("001"));

        // Reset built-in prompt restores original seed prompt from classpath
        var resetResp = controller.resetStylePrompt("001");
        assertEquals(HttpStatus.OK, resetResp.getStatusCode());
        assertNotNull(resetResp.getBody().getData().getSystemPrompt());
        assertNotEquals("Custom edited prompt", resetResp.getBody().getData().getSystemPrompt());

        // Custom style can be deleted
        StyleTemplate custom = StyleTemplate.builder()
                .id(999L)
                .styleCode("cyber-test")
                .name("Cyber Neon Test")
                .isBuiltin(false)
                .build();
        when(styleRepo.findByStyleCode("cyber-test")).thenReturn(Optional.of(custom));
        var delResp = controller.deleteStyle("cyber-test");
        assertEquals(HttpStatus.OK, delResp.getStatusCode());
        verify(styleRepo, times(1)).delete(custom);
    }

    @Test
    void phongcachService_editSceneSegmentsChargesProportionalCostAndPreservesOtherSegments() {
        MarketingConfigService cfgService = mock(MarketingConfigService.class);
        WorkspaceRunService runService = mock(WorkspaceRunService.class);
        MarketingLlmHelper llmHelper = mock(MarketingLlmHelper.class);
        StyleSceneValidator validator = new StyleSceneValidator();
        StyleSceneRepository sceneRepo = mock(StyleSceneRepository.class);
        StyleScenePersistenceHelper persistenceHelper = mock(StyleScenePersistenceHelper.class);
        StyleTemplateRepository styleRepo = mock(StyleTemplateRepository.class);

        MarketingFeatureConfig cfg = MarketingFeatureConfig.builder()
                .phongcachSceneCost(new BigDecimal("50.00"))
                .phongcachIsActive(true)
                .phongcachSystemPromptExtra("Global Rule")
                .build();
        when(cfgService.getOrCreateConfig()).thenReturn(cfg);

        StyleTemplate customStyle = StyleTemplate.builder()
                .id(1L)
                .styleCode("1")
                .name("Hố Đen")
                .systemPrompt("CUSTOM BLACKHOLE PROMPT")
                .isActive(true)
                .build();
        when(styleRepo.findByStyleCode("1")).thenReturn(Optional.of(customStyle));

        String origHtml1 = "<!DOCTYPE html><html><head><link rel=\"stylesheet\" href=\"/scene-runtime/fonts.css\" /><script src=\"/scene-runtime/scene.js\"></script></head><body><div id=\"root\" data-duration=\"5\" data-width=\"1080\" data-height=\"1920\">S1</div><script>window.VideoScene.define({ duration: 5, fps: 30, render(t) {} });</script></body></html>";
        String origHtml2 = "<!DOCTYPE html><html><head><link rel=\"stylesheet\" href=\"/scene-runtime/fonts.css\" /><script src=\"/scene-runtime/scene.js\"></script></head><body><div id=\"root\" data-duration=\"7\" data-width=\"1080\" data-height=\"1920\">S2_OLD</div><script>window.VideoScene.define({ duration: 7, fps: 30, render(t) {} });</script></body></html>";
        String origHtml3 = "<!DOCTYPE html><html><head><link rel=\"stylesheet\" href=\"/scene-runtime/fonts.css\" /><script src=\"/scene-runtime/scene.js\"></script></head><body><div id=\"root\" data-duration=\"10\" data-width=\"1080\" data-height=\"1920\">S3</div><script>window.VideoScene.define({ duration: 10, fps: 30, render(t) {} });</script></body></html>";
        String origHtml4 = "<!DOCTYPE html><html><head><link rel=\"stylesheet\" href=\"/scene-runtime/fonts.css\" /><script src=\"/scene-runtime/scene.js\"></script></head><body><div id=\"root\" data-duration=\"10\" data-width=\"1080\" data-height=\"1920\">S4_OLD</div><script>window.VideoScene.define({ duration: 10, fps: 30, render(t) {} });</script></body></html>";
        String origHtml5 = "<!DOCTYPE html><html><head><link rel=\"stylesheet\" href=\"/scene-runtime/fonts.css\" /><script src=\"/scene-runtime/scene.js\"></script></head><body><div id=\"root\" data-duration=\"8\" data-width=\"1080\" data-height=\"1920\">S5</div><script>window.VideoScene.define({ duration: 8, fps: 30, render(t) {} });</script></body></html>";

        String segJson = "["
                + "{\"segmentId\":\"seg-1\",\"index\":1,\"startSec\":0,\"endSec\":5,\"timeRange\":\"0:00 - 0:05\",\"visualPrompt\":\"V1\",\"voiceoverText\":\"VO1\",\"htmlCode\":" + escapeJson(origHtml1) + "},"
                + "{\"segmentId\":\"seg-2\",\"index\":2,\"startSec\":5,\"endSec\":12,\"timeRange\":\"0:05 - 0:12\",\"visualPrompt\":\"V2\",\"voiceoverText\":\"VO2\",\"htmlCode\":" + escapeJson(origHtml2) + "},"
                + "{\"segmentId\":\"seg-3\",\"index\":3,\"startSec\":12,\"endSec\":22,\"timeRange\":\"0:12 - 0:22\",\"visualPrompt\":\"V3\",\"voiceoverText\":\"VO3\",\"htmlCode\":" + escapeJson(origHtml3) + "},"
                + "{\"segmentId\":\"seg-4\",\"index\":4,\"startSec\":22,\"endSec\":32,\"timeRange\":\"0:22 - 0:32\",\"visualPrompt\":\"V4\",\"voiceoverText\":\"VO4\",\"htmlCode\":" + escapeJson(origHtml4) + "},"
                + "{\"segmentId\":\"seg-5\",\"index\":5,\"startSec\":32,\"endSec\":40,\"timeRange\":\"0:32 - 0:40\",\"visualPrompt\":\"V5\",\"voiceoverText\":\"VO5\",\"htmlCode\":" + escapeJson(origHtml5) + "}"
                + "]";

        User user = User.builder().id(7L).email("u@example.com").build();
        StyleScene existing = StyleScene.builder()
                .id(10L)
                .sceneUuid("scn_existing")
                .user(user)
                .templateId("1")
                .templateName("Hố Đen")
                .title("Hố Đen")
                .contentText("Hố đen")
                .durationSeconds(40)
                .htmlCode(origHtml1)
                .scriptSegmentsJson(segJson)
                .editCount(0)
                .build();
        when(sceneRepo.findBySceneUuidAndUserId("scn_existing", 7L)).thenReturn(Optional.of(existing));

        String newHtml2 = "<!DOCTYPE html><html><head><link rel=\"stylesheet\" href=\"/scene-runtime/fonts.css\" /><script src=\"/scene-runtime/scene.js\"></script></head><body><div id=\"root\" data-duration=\"7\" data-width=\"1080\" data-height=\"1920\">S2_NEW</div><script>window.VideoScene.define({ duration: 7, fps: 30, render(t) {} });</script></body></html>";
        when(llmHelper.completePhongcach(contains("CUSTOM BLACKHOLE PROMPT"), anyString(), anyString(), eq("vi"), eq(8192)))
                .thenReturn(new ScriptLlmClient.RawCompletionResult(newHtml2, List.of(), null, null, null, null, null, null));

        ArgumentCaptor<String> savedSegsCaptor = ArgumentCaptor.forClass(String.class);
        when(persistenceHelper.updateEditedSegments(eq(7L), eq("scn_existing"), savedSegsCaptor.capture(), eq(origHtml1)))
                .thenReturn(existing);

        ArgumentCaptor<BigDecimal> costCaptor = ArgumentCaptor.forClass(BigDecimal.class);
        when(runService.startAsyncRun(eq(user), eq("scene_segment_edit"), eq("sedit"), costCaptor.capture(), any(), any()))
                .thenAnswer(inv -> {
                    WorkspaceRunService.RunTask task = inv.getArgument(5);
                    try {
                        task.execute((stage, partialHtml) -> {});
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                    return WorkspaceRunDto.builder().runUuid("sedit_1").status("DONE").build();
                });

        PhongcachService svc = new PhongcachService(
                cfgService, runService, llmHelper, validator, sceneRepo, persistenceHelper, styleRepo);

        EditStyleSceneSegmentsRequest req = EditStyleSceneSegmentsRequest.builder()
                .edits(List.of(
                        SegmentEditItem.builder().segmentId("seg-2").visualPrompt("V2 updated").voiceoverText("VO2 updated").build(),
                        SegmentEditItem.builder().segmentId("seg-4").visualPrompt("V4 updated").voiceoverText("VO4 updated").build()
                ))
                .build();

        WorkspaceRunDto run = svc.editSceneSegmentsRun(user, "scn_existing", req);
        assertEquals("DONE", run.getStatus());
        // 50.00 / 5 total segments * 2 selected segments = 20.00
        assertEquals(new BigDecimal("20.00"), costCaptor.getValue());
        verify(llmHelper, times(2)).completePhongcach(contains("Global Rule"), anyString(), anyString(), eq("vi"), eq(8192));

        String mergedJson = savedSegsCaptor.getValue();
        assertTrue(mergedJson.contains("S2_NEW"));
        assertTrue(mergedJson.contains("V2 updated"));
        assertTrue(mergedJson.contains("S1"));
        assertTrue(mergedJson.contains("S3"));
        assertTrue(mergedJson.contains("S5"));
        assertFalse(mergedJson.contains("S2_OLD"));
        assertFalse(mergedJson.contains("S4_OLD"));
    }

    @Test
    void workspaceRunService_serializesStyleSceneDtoWithLocalDateTimeAndDeserializesInGetRun() {
        WorkspaceRunRepository runRepo = mock(WorkspaceRunRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        WalletService walletService = mock(WalletService.class);
        RequestAuditService auditService = mock(RequestAuditService.class);

        User owner = User.builder().id(99L).email("scene@example.com").build();
        when(userRepo.findById(99L)).thenReturn(Optional.of(owner));
        when(walletService.getOrCreateWallet(owner)).thenReturn(
                Wallet.builder().user(owner).balance(new BigDecimal("100.00")).reserved(BigDecimal.ZERO).build());

        StyleSceneDto dto = StyleSceneDto.builder()
                .sceneUuid("scn_dt_test")
                .templateId("001")
                .templateName("Hố đen giả định")
                .title("Test Scene")
                .durationSeconds(10)
                .htmlCode("<!DOCTYPE html><html></html>")
                .segments(List.of(StyleSceneDto.StyleSceneSegmentDto.builder()
                        .segmentId("seg-1")
                        .index(1)
                        .startSec(0)
                        .endSec(10)
                        .timeRange("0:00 - 0:10")
                        .visualPrompt("Black hole glow")
                        .updatedAt(LocalDateTime.of(2026, 12, 17, 17, 45, 0))
                        .build()))
                .createdAt(LocalDateTime.of(2026, 12, 17, 17, 45, 0))
                .build();

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        when(runRepo.transitionActiveRun(
                eq("scn_dt_run"), eq("DONE"), eq("saving"), jsonCaptor.capture(), isNull(), eq(false), any()))
                .thenReturn(1);

        WorkspaceRunService service = new WorkspaceRunService(
                runRepo, userRepo, walletService, auditService, noopTxManager());
        service.executeBackgroundRun("scn_dt_run", 99L, new BigDecimal("50.00"), updater -> dto);

        String savedJson = jsonCaptor.getValue();
        assertNotNull(savedJson, "StyleSceneDto with LocalDateTime must serialize cleanly instead of returning null");
        assertTrue(savedJson.contains("\"sceneUuid\":\"scn_dt_test\""));
        assertTrue(savedJson.contains("\"createdAt\":\"2026-12-17T17:45:00\""));
        assertTrue(savedJson.contains("\"updatedAt\":\"2026-12-17T17:45:00\""));
        verify(walletService, times(1)).settleCredits(owner, new BigDecimal("50.00"), "scn_dt_run");

        WorkspaceRun doneRun = WorkspaceRun.builder()
                .id(10L)
                .runUuid("scn_dt_run")
                .user(owner)
                .kind("scene_write")
                .status("DONE")
                .stage("saving")
                .resultJson(savedJson)
                .costCredits(new BigDecimal("50.00"))
                .refunded(false)
                .build();
        when(runRepo.findByRunUuidAndUserId("scn_dt_run", 99L)).thenReturn(Optional.of(doneRun));

        WorkspaceRunDto polled = service.getRun(owner, "scn_dt_run");
        assertEquals("DONE", polled.getStatus());
        assertNotNull(polled.getResult());
        assertTrue(polled.getResult() instanceof Map);
        @SuppressWarnings("unchecked")
        Map<String, Object> resultMap = (Map<String, Object>) polled.getResult();
        assertEquals("scn_dt_test", resultMap.get("sceneUuid"));
    }

    @Test
    void phongcachController_getLiveQueueReturnsActiveRunsAndCreatedVideos() {
        AuthService authService = mock(AuthService.class);
        MarketingConfigService cfgService = mock(MarketingConfigService.class);
        WorkspaceRunRepository runRepo = mock(WorkspaceRunRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        WalletService walletService = mock(WalletService.class);
        RequestAuditService auditService = mock(RequestAuditService.class);
        MarketingLlmHelper llmHelper = mock(MarketingLlmHelper.class);
        StyleSceneRepository sceneRepo = mock(StyleSceneRepository.class);
        StyleScenePersistenceHelper persistenceHelper = mock(StyleScenePersistenceHelper.class);
        StyleTemplateRepository styleRepo = mock(StyleTemplateRepository.class);

        User owner = User.builder().id(55L).email("creator@example.com").build();
        when(authService.getCurrentUser()).thenReturn(owner);
        when(walletService.getOrCreateWallet(owner)).thenReturn(
                Wallet.builder().user(owner).balance(new BigDecimal("120.00")).reserved(BigDecimal.ZERO).build());

        WorkspaceRun runningJob = WorkspaceRun.builder()
                .id(1L)
                .runUuid("scn_live_1")
                .user(owner)
                .kind("scene_write")
                .status("RUNNING")
                .stage("writing")
                .costCredits(new BigDecimal("50.00"))
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        WorkspaceRun doneJob = WorkspaceRun.builder()
                .id(2L)
                .runUuid("scn_live_0")
                .user(owner)
                .kind("scene_segment_edit")
                .status("DONE")
                .stage("saving")
                .costCredits(new BigDecimal("10.00"))
                .build();
        when(runRepo.findByUserIdAndKindInOrderByCreatedAtDesc(eq(55L), any(), any(Pageable.class)))
                .thenReturn(List.of(runningJob, doneJob));

        StyleScene finishedScene = StyleScene.builder()
                .id(101L)
                .sceneUuid("scn_finished_1")
                .user(owner)
                .templateId("001")
                .templateName("Hố đen giả định")
                .title("Black Hole Ep 1")
                .durationSeconds(30)
                .voiceEnabled(true)
                .voiceConfigJson("{\"enabled\":true,\"provider\":\"leonix-free\",\"modelId\":\"Leonix Free\",\"voiceId\":\"ngoc_lam\",\"voiceName\":\"Ngọc Lam\",\"languageCode\":\"vi\",\"speed\":1.0,\"pitch\":0,\"emotion\":\"None\"}")
                .scriptSegmentsJson("[{\"segmentId\":\"seg-1\",\"index\":1,\"startSec\":0,\"endSec\":10,\"timeRange\":\"0:00 - 0:10\",\"visualPrompt\":\"V1\",\"voiceoverText\":\"VO1\",\"voiceAudioUrl\":\"/media/voice-seg1.wav\"}]")
                .htmlCode("<!DOCTYPE html><html></html>")
                .build();
        when(sceneRepo.findByUserIdOrderByCreatedAtDesc(eq(55L), any(Pageable.class)))
                .thenReturn(List.of(finishedScene));

        WorkspaceRunService realRunSvc = new WorkspaceRunService(
                runRepo, userRepo, walletService, auditService, noopTxManager());
        PhongcachService phongcachSvc = new PhongcachService(
                cfgService, realRunSvc, llmHelper, new StyleSceneValidator(), sceneRepo, persistenceHelper, styleRepo);
        PhongcachController controller = new PhongcachController(authService, phongcachSvc);

        var resp = controller.getLiveQueue(20);
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        PhongcachQueueStateDto state = resp.getBody().getData();
        assertNotNull(state);
        assertEquals(1, state.getRunningCount());
        assertEquals(2, state.getActiveRuns().size());
        assertEquals(1, state.getScenes().size());

        StyleSceneDto dto = state.getScenes().get(0);
        assertTrue(Boolean.TRUE.equals(dto.getVoiceEnabled()));
        assertNotNull(dto.getVoiceConfig());
        assertEquals("ngoc_lam", dto.getVoiceConfig().getVoiceId());
        assertEquals("/media/voice-seg1.wav", dto.getSegments().get(0).getVoiceAudioUrl());
    }

    @Test
    void phongcachService_editSceneSegmentsPreservesUneditedVoiceAudioAndUpdatesEditedVoiceAudio() {
        MarketingConfigService cfgService = mock(MarketingConfigService.class);
        WorkspaceRunService runService = mock(WorkspaceRunService.class);
        MarketingLlmHelper llmHelper = mock(MarketingLlmHelper.class);
        StyleSceneValidator validator = new StyleSceneValidator();
        StyleSceneRepository sceneRepo = mock(StyleSceneRepository.class);
        StyleScenePersistenceHelper persistenceHelper = mock(StyleScenePersistenceHelper.class);
        StyleTemplateRepository styleRepo = mock(StyleTemplateRepository.class);

        MarketingFeatureConfig cfg = MarketingFeatureConfig.builder()
                .phongcachSceneCost(new BigDecimal("40.00"))
                .phongcachIsActive(true)
                .build();
        when(cfgService.getOrCreateConfig()).thenReturn(cfg);

        String h1 = "<!DOCTYPE html><html><head><link rel=\"stylesheet\" href=\"/scene-runtime/fonts.css\" /><script src=\"/scene-runtime/scene.js\"></script></head><body><div id=\"root\" data-duration=\"5\" data-width=\"1080\" data-height=\"1920\">S1</div><script>window.VideoScene.define({ duration: 5, fps: 30, render(t) {} });</script></body></html>";
        String h2 = "<!DOCTYPE html><html><head><link rel=\"stylesheet\" href=\"/scene-runtime/fonts.css\" /><script src=\"/scene-runtime/scene.js\"></script></head><body><div id=\"root\" data-duration=\"5\" data-width=\"1080\" data-height=\"1920\">S2</div><script>window.VideoScene.define({ duration: 5, fps: 30, render(t) {} });</script></body></html>";
        String segJson = "["
                + "{\"segmentId\":\"seg-1\",\"index\":1,\"startSec\":0,\"endSec\":5,\"timeRange\":\"0:00 - 0:05\",\"visualPrompt\":\"V1\",\"voiceoverText\":\"VO1\",\"voiceAudioUrl\":\"/media/vo1-old.wav\",\"htmlCode\":" + escapeJson(h1) + "},"
                + "{\"segmentId\":\"seg-2\",\"index\":2,\"startSec\":5,\"endSec\":10,\"timeRange\":\"0:05 - 0:10\",\"visualPrompt\":\"V2\",\"voiceoverText\":\"VO2\",\"voiceAudioUrl\":\"/media/vo2-keep.wav\",\"htmlCode\":" + escapeJson(h2) + "}"
                + "]";

        User user = User.builder().id(8L).email("vo@example.com").build();
        StyleScene existing = StyleScene.builder()
                .id(20L)
                .sceneUuid("scn_vo_edit")
                .user(user)
                .templateId("001")
                .templateName("Hố đen")
                .title("VO Test")
                .contentText("Test")
                .durationSeconds(10)
                .htmlCode(h1)
                .scriptSegmentsJson(segJson)
                .build();
        when(sceneRepo.findBySceneUuidAndUserId("scn_vo_edit", 8L)).thenReturn(Optional.of(existing));

        when(llmHelper.completePhongcach(anyString(), anyString(), anyString(), eq("vi"), eq(8192)))
                .thenReturn(new ScriptLlmClient.RawCompletionResult(h1, List.of(), null, null, null, null, null, null));

        ArgumentCaptor<String> savedSegsCaptor = ArgumentCaptor.forClass(String.class);
        when(persistenceHelper.updateEditedSegments(eq(8L), eq("scn_vo_edit"), savedSegsCaptor.capture(), eq(h1)))
                .thenReturn(existing);
        when(runService.startAsyncRun(eq(user), eq("scene_segment_edit"), eq("sedit"), any(), any(), any()))
                .thenAnswer(inv -> {
                    WorkspaceRunService.RunTask task = inv.getArgument(5);
                    try {
                        task.execute((stage, partialHtml) -> {});
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                    return WorkspaceRunDto.builder().runUuid("sedit_vo").status("DONE").build();
                });

        PhongcachService svc = new PhongcachService(
                cfgService, runService, llmHelper, validator, sceneRepo, persistenceHelper, styleRepo);

        svc.editSceneSegmentsRun(user, "scn_vo_edit", EditStyleSceneSegmentsRequest.builder()
                .edits(List.of(SegmentEditItem.builder()
                        .segmentId("seg-1")
                        .visualPrompt("V1 new")
                        .voiceoverText("VO1 new")
                        .voiceAudioUrl("/media/vo1-new.wav")
                        .build()))
                .build());

        String outJson = savedSegsCaptor.getValue();
        assertTrue(outJson.contains("/media/vo1-new.wav"));
        assertTrue(outJson.contains("/media/vo2-keep.wav"));
        assertFalse(outJson.contains("/media/vo1-old.wav"));
    }

    @Test
    void phongcachController_updateSubtitlePersistsNormalizedSubtitleConfig() {
        MarketingConfigService cfgService = mock(MarketingConfigService.class);
        WorkspaceRunService runService = mock(WorkspaceRunService.class);
        MarketingLlmHelper llmHelper = mock(MarketingLlmHelper.class);
        StyleSceneValidator validator = new StyleSceneValidator();
        StyleSceneRepository sceneRepo = mock(StyleSceneRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        StyleTemplateRepository styleRepo = mock(StyleTemplateRepository.class);

        User user = User.builder().id(77L).email("sub@example.com").build();
        AuthService authService = mock(AuthService.class);
        when(authService.getCurrentUser()).thenReturn(user);

        StyleScene scene = StyleScene.builder()
                .id(31L)
                .sceneUuid("scn_sub_1")
                .user(user)
                .templateId("001")
                .templateName("Hố đen")
                .title("Sub Test")
                .contentText("Test")
                .durationSeconds(10)
                .subtitleEnabled(true)
                .htmlCode("<!DOCTYPE html><html></html>")
                .build();
        when(sceneRepo.findBySceneUuidAndUserId("scn_sub_1", 77L)).thenReturn(Optional.of(scene));
        when(sceneRepo.save(any(StyleScene.class))).thenAnswer(inv -> inv.getArgument(0));

        StyleScenePersistenceHelper helper = new StyleScenePersistenceHelper(sceneRepo, userRepo);
        PhongcachService svc = new PhongcachService(
                cfgService, runService, llmHelper, validator, sceneRepo, helper, styleRepo);
        PhongcachController controller = new PhongcachController(authService, svc);

        var resp = controller.updateSubtitle(
                "scn_sub_1",
                UpdateStyleSceneSubtitleRequest.builder()
                        .subtitleEnabled(false)
                        .subtitleConfig(StyleSceneDto.PhongcachSubtitleConfigDto.builder()
                                .enabled(false)
                                .mode("sentence")
                                .position("middle")
                                .fontSize(60)
                                .build())
                        .build()
        );

        assertEquals(HttpStatus.OK, resp.getStatusCode());
        StyleSceneDto dto = resp.getBody().getData();
        assertNotNull(dto);
        assertFalse(Boolean.TRUE.equals(dto.getSubtitleEnabled()));
        assertNotNull(dto.getSubtitleConfig());
        assertEquals("sentence", dto.getSubtitleConfig().getMode());
        assertEquals("middle", dto.getSubtitleConfig().getPosition());
        assertEquals(60, dto.getSubtitleConfig().getFontSize());
    }

    @Test
    void sceneWriterPromptAndValidator_supportThreeAndWebglShaderSelfHostedRuntime() {
        String prompt = PhongcachService.buildSceneWriterSystemPrompt(
                10, "Keep contrast high", List.of("webgl-shader", "three", "dom"));
        assertTrue(prompt.contains("/scene-runtime/vendor/three.module.js"));
        assertTrue(prompt.contains("THREE.WebGLRenderer"));
        assertTrue(prompt.contains("webgl-shader"));

        StyleSceneValidator validator = new StyleSceneValidator();
        String rawHtml = "```html\n<!DOCTYPE html><html><head><link rel=\"stylesheet\" href=\"/scene-runtime/fonts.css\" />"
                + "<script src=\"/scene-runtime/scene.js\"></script>"
                + "<script src=\"./vendor/gsap.min.js\"></script></head>"
                + "<body><div id=\"root\" data-duration=\"10\" data-width=\"1080\" data-height=\"1920\">"
                + "<canvas id=\"c\"></canvas></div>"
                + "<script type=\"module\">import * as THREE from 'three'; window.VideoScene.define({ duration: 10, fps: 30, render(t) {} });</script>"
                + "</body></html>\n```";

        String normalized = validator.stripCodeFencesAndEnsureRuntime(rawHtml, 10);
        assertTrue(normalized.contains("/scene-runtime/vendor/three.module.js"));
        assertTrue(normalized.contains("/scene-runtime/vendor/gsap.min.js"));
        var res = validator.validate(normalized);
        assertTrue(res.valid(), () -> "Expected valid HTML, got: " + res.violations());
    }

    private static String escapeJson(String raw) {
        return "\"" + raw.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
