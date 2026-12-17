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
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.features.requestaudit.RequestAuditService;
import com.example.myapp.features.script.ScriptConfig;
import com.example.myapp.features.script.ScriptConfigRepository;
import com.example.myapp.features.script.ScriptLlmClient;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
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
}
