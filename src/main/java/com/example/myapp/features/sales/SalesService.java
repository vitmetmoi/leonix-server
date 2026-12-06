package com.example.myapp.features.sales;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.sales.dto.*;

import java.util.List;

public interface SalesService {
    SalesDraftDto getDraft(User user);
    SalesDraftDto saveDraft(User user, SalesDraftDto draft);
    SalesAnalyzeProductResponse analyzeProductUrl(SalesAnalyzeProductRequest request);
    SalesStoryboardResponse createStoryboard(User user, CreateSalesStoryboardRequest request);
    SalesStoryboardResponse updateScenes(User user, String storyboardUuid, UpdateSalesScenesRequest request);
    SalesStoryboardResponse renderStoryboard(User user, String storyboardUuid, RenderSalesStoryboardRequest request);
    List<SalesStoryboardResponse> getQueue(User user, int limit);
    void deleteStoryboard(User user, String storyboardUuid);
}
