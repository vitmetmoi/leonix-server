package com.example.myapp.features.sales;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.sales.dto.*;

import java.util.List;

public interface SalesService {
    SalesDraftDto getDraft(User user);
    SalesDraftDto saveDraft(User user, SalesDraftDto draft);
    SalesAnalyzeProductResponse analyzeProductUrl(SalesAnalyzeProductRequest request);
    SalesStoryboardResponse createStoryboard(User user, CreateSalesStoryboardRequest request);
    SalesStoryboardResponse selectConcept(User user, String storyboardUuid, SelectSalesConceptRequest request);
    SalesStoryboardResponse regenerateScript(User user, String storyboardUuid);
    SalesStoryboardResponse updateStep(User user, String storyboardUuid, UpdateSalesStepRequest request);
    SalesStoryboardResponse updateTvcSettings(User user, String storyboardUuid, SalesTvcSettingsDto settings);
    SalesStoryboardResponse updateScenes(User user, String storyboardUuid, UpdateSalesScenesRequest request);
    SalesStoryboardResponse approveScenes(User user, String storyboardUuid, ApproveSalesScenesRequest request);
    SalesStoryboardResponse generateStills(User user, String storyboardUuid, GenerateSalesStillsRequest request);
    SalesStoryboardResponse approveStills(User user, String storyboardUuid, ApproveSalesStillsRequest request);
    SalesStoryboardResponse generateTvcImage(User user, String storyboardUuid, GenerateSalesTvcImageRequest request);
    SalesStoryboardResponse renderStoryboard(User user, String storyboardUuid, RenderSalesStoryboardRequest request);
    SalesStoryboardResponse qaScene(User user, String storyboardUuid, QaSalesSceneRequest request);
    SalesStoryboardResponse mixAudio(User user, String storyboardUuid, MixSalesAudioRequest request);
    SalesStoryboardResponse exportFinalVideo(User user, String storyboardUuid, ExportSalesFinalRequest request);
    void handleCompletedVideoJob(String jobUuid);
    void handleCompletedImageJob(String jobUuid);
    List<SalesStoryboardResponse> getQueue(User user, int limit);
    void deleteStoryboard(User user, String storyboardUuid);
}
