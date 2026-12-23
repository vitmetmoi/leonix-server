package com.example.myapp.features.admin;

import com.example.myapp.features.admin.dto.*;
import com.example.myapp.features.gateway.AiDispatchGroup;
import com.example.myapp.features.gateway.AiModel;
import com.example.myapp.features.gateway.AiModelPricing;
import com.example.myapp.features.gateway.AiUpstreamEndpoint;

import java.math.BigDecimal;
import java.util.List;

public interface AdminService {
    AdminOverviewResponse getOverview();
    List<AdminUserResponse> listUsers(String query, String role, int page, int size);
    AdminSendEmailResponse sendEmail(AdminSendEmailRequest request);
    void adjustUserBalance(Long userId, BigDecimal amount, String reason);
    void updateUserRole(Long userId, String role);
    AdminUserResponse updateUser(Long userId, AdminUpdateUserRequest request);
    List<AdminJobResponse> listJobs(String serviceType, String status, int page, int size);
    void cancelAndRefundJob(String jobUuid);
    void retryJob(String jobUuid);
    List<AdminModelResponse> listModels();
    AdminModelResponse saveModel(AdminModelRequest request);
    void deleteModel(String id);
    void attachModelToCluster(String modelId, Long dispatchGroupId);
    void toggleModelStatus(String modelId, Boolean isActive, Boolean isMaintenance);
    List<AiDispatchGroup> listDispatchGroups();
    AiDispatchGroup saveDispatchGroup(AdminDispatchGroupRequest request);
    void deleteDispatchGroup(Long id);
    AiUpstreamEndpoint saveUpstreamEndpoint(AdminUpstreamEndpointRequest request);
    void toggleUpstreamStatus(Long endpointId, Boolean isActive);
    void deleteUpstreamEndpoint(Long id);
    List<AdminPaymentResponse> listPayments(int page, int size);
    List<AdminPaymentResponse> listPayments(String query, String status, int page, int size);
    AdminPaymentResponse getPayment(String paymentId);
    AdminPaymentResponse createPayment(AdminCreatePaymentRequest request);
    AdminPaymentResponse updatePayment(String paymentId, AdminUpdatePaymentRequest request);
    void cancelPayment(String paymentId);
    void deletePayment(String paymentId, boolean force);
    void manualApprovePayment(String paymentId);
    List<AiModelPricing> listPricing();
    AiModelPricing savePricing(AdminPricingRequest request);
    AiModelPricing updatePricing(Long id, BigDecimal sellPrice, BigDecimal costPrice);
    void deletePricing(Long id);

    com.example.myapp.features.admin.dto.AdminUpstreamFetchResponse fetchUpstreamModels(
            com.example.myapp.features.admin.dto.AdminUpstreamFetchRequest request);

    com.example.myapp.features.admin.dto.AdminBulkSyncModelsResponse bulkSyncModels(
            com.example.myapp.features.admin.dto.AdminBulkSyncModelsRequest request);

    AdminBulkCreateDispatchGroupsResponse bulkCreateDispatchGroups(AdminBulkCreateDispatchGroupsRequest request);

    AdminBulkDeleteDispatchGroupsResponse bulkDeleteDispatchGroups(AdminBulkDeleteDispatchGroupsRequest request);

    AdminBulkUpstreamEndpointsResponse bulkCreateUpstreamEndpoints(AdminBulkCreateUpstreamEndpointsRequest request);

    AdminBulkUpstreamEndpointsResponse bulkUpdateUpstreamEndpoints(AdminBulkUpdateUpstreamEndpointsRequest request);

    AdminBulkUpstreamEndpointsResponse bulkDeleteUpstreamEndpoints(AdminBulkDeleteUpstreamEndpointsRequest request);

    AdminBulkUpdateModelsResponse bulkUpdateModels(AdminBulkUpdateModelsRequest request);

    List<AdminProviderResponse> listProviders(String serviceType);
    AdminProviderResponse saveProvider(AdminProviderRequest request);
    AdminProviderResponse renameAndSaveProvider(String existingId, AdminProviderRequest request);
    int bulkUpdateProviders(AdminBulkUpdateProvidersRequest request);
    void deleteProvider(String id);
}
