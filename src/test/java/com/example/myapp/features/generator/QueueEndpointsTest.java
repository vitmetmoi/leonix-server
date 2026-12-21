package com.example.myapp.features.generator;

import com.example.myapp.features.aieditor.AiEditorController;
import com.example.myapp.features.aieditor.AiEditorService;
import com.example.myapp.features.aieditor.dto.AiEditorDtos.AiEditorProjectDto;
import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.dubbing.DubbingController;
import com.example.myapp.features.dubbing.DubbingService;
import com.example.myapp.features.flow.FlowController;
import com.example.myapp.features.flow.FlowService;
import com.example.myapp.features.flow.dto.FlowDtos.FlowStoryboardDto;
import com.example.myapp.features.gateway.AiGatewayService;
import com.example.myapp.features.gateway.AiModel;
import com.example.myapp.features.gateway.AiModelRepository;
import com.example.myapp.features.gateway.AiProviderRepository;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.library.MediaAssetController;
import com.example.myapp.features.library.MediaAssetService;
import com.example.myapp.features.marketing.*;
import com.example.myapp.features.marketing.dto.StyleSceneDto;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.features.requestaudit.RequestAuditService;
import com.example.myapp.features.voice.VoiceController;
import com.example.myapp.features.voice.VoiceService;
import com.example.myapp.features.wallet.WalletService;
import com.example.myapp.features.workflow.WorkflowController;
import com.example.myapp.features.workflow.WorkflowService;
import com.example.myapp.features.workflow.dto.WorkflowDtos.WorkflowDto;
import com.example.myapp.features.workspace.ProjectRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class QueueEndpointsTest {

    @Mock
    private AiJobRepository aiJobRepository;
    @Mock
    private JobReferenceMediaRepository jobReferenceMediaRepository;
    @Mock
    private AiModelRepository aiModelRepository;
    @Mock
    private AiProviderRepository aiProviderRepository;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private WalletService walletService;
    @Mock
    private AiGatewayService aiGatewayService;
    @Mock
    private com.example.myapp.features.library.MediaAssetRepository mediaAssetRepository;
    @Mock
    private JobMediaService jobMediaService;
    @Mock
    private RequestAuditService requestAuditService;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private AiJobServiceImpl aiJobService;

    @Test
    void aiJobServiceGetQueueClampsLimitAndNormalizesServiceType() {
        User user = User.builder().id(9L).email("u@example.com").password("p").fullName("U").role("USER").build();
        AiModel model = AiModel.builder().id("veo-3").name("Veo 3").serviceType("VIDEO").build();
        AiJob completedJob = AiJob.builder()
                .id(1L)
                .jobUuid("job-uuid-1")
                .user(user)
                .model(model)
                .serviceType("VIDEO")
                .inputMode("t2v")
                .prompt("Ocean drone shot")
                .status("COMPLETED")
                .progress(100)
                .costCredits(BigDecimal.TEN)
                .outputMediaUrl("/uploads/done.mp4")
                .build();

        when(aiJobRepository.findJobs(eq(9L), eq("VIDEO"), isNull(), any(Pageable.class)))
                .thenReturn(List.of(completedJob));

        List<AiJobResponse> result = aiJobService.getQueue(user, " video ", 500);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(aiJobRepository).findJobs(eq(9L), eq("VIDEO"), isNull(), pageableCaptor.capture());
        assertEquals(50, pageableCaptor.getValue().getPageSize());
        assertEquals(1, result.size());
        assertEquals("COMPLETED", result.get(0).getStatus());
        assertEquals("/uploads/done.mp4", result.get(0).getOutputUrl());
    }

    @Test
    void allFeatureControllersExposeQueueEndpoints() {
        User user = User.builder().id(3L).email("q@example.com").password("p").fullName("Q").role("USER").build();
        AuthService authService = mock(AuthService.class);
        when(authService.getCurrentUser()).thenReturn(user);

        AiJobService mockJobService = mock(AiJobService.class);
        AiJobResponse sampleJob = AiJobResponse.builder().jobUuid("j1").status("COMPLETED").build();
        when(mockJobService.getQueue(eq(user), any(), eq(20))).thenReturn(List.of(sampleJob));

        AiJobController aiJobController = new AiJobController(mockJobService, authService);
        assertEquals(1, aiJobController.getQueue("VIDEO", 20).getBody().getData().size());
        assertEquals(1, aiJobController.getVideoQueue(20).getBody().getData().size());
        assertEquals(1, aiJobController.getImageQueue(20).getBody().getData().size());
        assertEquals(1, aiJobController.getVoiceQueue(20).getBody().getData().size());

        VoiceController voiceController = new VoiceController(authService, mock(VoiceService.class), mockJobService);
        assertEquals(1, voiceController.getQueue(20).getBody().getData().size());

        BannerAdService bannerAdService = mock(BannerAdService.class);
        when(bannerAdService.getQueue(user, 20)).thenReturn(List.of(sampleJob));
        BannerAdController bannerController = new BannerAdController(authService, bannerAdService);
        assertEquals(1, bannerController.getQueue(20).getBody().getData().size());

        FlowService flowService = mock(FlowService.class);
        when(flowService.getQueue(user, null, 20)).thenReturn(List.of(FlowStoryboardDto.builder().id(1L).build()));
        FlowController flowController = new FlowController(authService, flowService);
        assertEquals(1, flowController.getQueue(null, 20).getBody().getData().size());

        PhongcachService phongcachService = mock(PhongcachService.class);
        when(phongcachService.getQueue(user, 20)).thenReturn(List.of(StyleSceneDto.builder().sceneUuid("scn-1").build()));
        PhongcachController phongcachController = new PhongcachController(authService, phongcachService);
        assertEquals(1, phongcachController.getQueue(20).getBody().getData().size());

        WorkspaceRunService runService = mock(WorkspaceRunService.class);
        when(runService.listQueue(user, 20)).thenReturn(List.of(WorkspaceRunDto.builder().runUuid("run-1").build()));
        MarketingWorkspaceController marketingController = new MarketingWorkspaceController(
                authService, mock(MarketingConfigService.class), mock(WorkspaceDraftService.class), runService);
        assertEquals(1, marketingController.getQueue(20).getBody().getData().size());

        ThreadAndShortVideoController threadController = new ThreadAndShortVideoController(
                authService, mock(ThreadImportService.class), runService);
        assertEquals(1, threadController.getThreadQueue(20).getBody().getData().size());

        WorkflowService workflowService = mock(WorkflowService.class);
        when(workflowService.getQueue(user, null, 20)).thenReturn(List.of(WorkflowDto.builder().workflowUuid("wf-1").build()));
        WorkflowController workflowController = new WorkflowController(authService, workflowService);
        assertEquals(1, workflowController.getQueue(null, 20).getBody().getData().size());

        AiEditorService aiEditorService = mock(AiEditorService.class);
        when(aiEditorService.getQueue(user, 20)).thenReturn(List.of(AiEditorProjectDto.builder().editorUuid("ed-1").build()));
        AiEditorController aiEditorController = new AiEditorController(authService, aiEditorService);
        assertEquals(1, aiEditorController.getQueue(20).getBody().getData().size());

        DubbingController dubbingController = new DubbingController(authService, mock(DubbingService.class), mockJobService);
        assertEquals(1, dubbingController.getQueue(20).getBody().getData().size());

        MediaAssetController libraryController = new MediaAssetController(mock(MediaAssetService.class), authService, mockJobService);
        assertEquals(1, libraryController.getQueue(null, 20).getBody().getData().size());
    }
}
