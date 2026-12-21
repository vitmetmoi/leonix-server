package com.example.myapp.features.admin;

import com.example.myapp.features.admin.dto.*;
import com.example.myapp.features.gateway.*;
import com.example.myapp.features.gateway.dto.AiModelDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class AdminBulkOperationsTest {

    @Autowired
    private AdminService adminService;

    @Autowired
    private AiDispatchGroupRepository dispatchGroupRepository;

    @Autowired
    private AiUpstreamEndpointRepository upstreamEndpointRepository;

    @Autowired
    private AiCapabilityRepository capabilityRepository;

    @Autowired
    private AiGatewayService aiGatewayService;

    @Test
    void bulkCreateDispatchGroups_createsMultipleClustersWithCustomizableInitialNode() {
        String uniq = UUID.randomUUID().toString().substring(0, 8);
        String explicitCode1 = "dg-bulk-flux-" + uniq;

        AdminBulkCreateDispatchGroupsRequest request = AdminBulkCreateDispatchGroupsRequest.builder()
                .clusters(List.of(
                        AdminBulkCreateDispatchGroupsRequest.ClusterItem.builder()
                                .groupCode(explicitCode1)
                                .name("Jenca FLUX Cluster " + uniq)
                                .build(),
                        AdminBulkCreateDispatchGroupsRequest.ClusterItem.builder()
                                .name("Jenca Grok Video " + uniq) // auto-slugify groupCode
                                .strategy("ROUND_ROBIN")
                                .build(),
                        AdminBulkCreateDispatchGroupsRequest.ClusterItem.builder()
                                .groupCode(explicitCode1) // duplicate inside request -> skipped cleanly
                                .name("Duplicate Should Skip")
                                .build()
                ))
                .strategy("PRIORITY_FAILOVER")
                .failoverStatusCodes("429,500,502,503")
                .maxRetriesPerUpstream(2)
                .timeoutMs(45000)
                .skipExisting(true)
                .initialNode(AdminBulkCreateDispatchGroupsRequest.InitialNodeTemplate.builder()
                        .name("Jenca Gateway Primary ({{CLUSTER_CODE}})")
                        .priority(2)
                        .weight(80)
                        .endpointUrl("https://api.jencastudio.com/v1/generations")
                        .pollingUrlTemplate("https://api.jencastudio.com/v1/jobs/{task_id}")
                        .httpMethod("POST")
                        .headersTemplate("{\"Authorization\": \"Bearer {{API_KEY}}\", \"Content-Type\": \"application/json\"}")
                        .apiKey("sk-jenca-shared-key")
                        .requestBodyTemplate("{\"model\": \"{{MODEL}}\", \"prompt\": \"{{PROMPT}}\"}")
                        .responseMapping("{\"job_id\": \"id\", \"output_url\": \"url\"}")
                        .pollResponseMapping("{\"status\": \"status\", \"output_url\": \"output_url\"}")
                        .isActive(true)
                        .build())
                .build();

        AdminBulkCreateDispatchGroupsResponse res = adminService.bulkCreateDispatchGroups(request);

        assertEquals(2, res.getClustersCreated());
        assertEquals(1, res.getClustersSkipped());
        assertEquals(2, res.getNodesCreated());
        assertEquals(List.of(explicitCode1), res.getSkippedGroupCodes());
        assertEquals(2, res.getGroups().size());

        AiDispatchGroup g1 = dispatchGroupRepository.findByGroupCode(explicitCode1).orElseThrow();
        assertEquals("Jenca FLUX Cluster " + uniq, g1.getName());
        assertEquals("PRIORITY_FAILOVER", g1.getStrategy());
        assertEquals(2, g1.getMaxRetriesPerUpstream());
        assertEquals(45000, g1.getTimeoutMs());

        List<AiUpstreamEndpoint> g1Nodes = upstreamEndpointRepository.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(g1.getId());
        assertEquals(1, g1Nodes.size());
        AiUpstreamEndpoint ep1 = g1Nodes.get(0);
        assertEquals("Jenca Gateway Primary (" + explicitCode1 + ")", ep1.getName());
        assertEquals(2, ep1.getPriority());
        assertEquals(80, ep1.getWeight());
        assertEquals("https://api.jencastudio.com/v1/generations", ep1.getEndpointUrl());
        assertEquals("https://api.jencastudio.com/v1/jobs/{task_id}", ep1.getPollingUrlTemplate());
        assertEquals("sk-jenca-shared-key", ep1.getApiKeyEncrypted());

        String autoCode2 = res.getCreatedGroupCodes().get(1);
        assertTrue(autoCode2.startsWith("dg-jenca-grok-video-"));
        AiDispatchGroup g2 = dispatchGroupRepository.findByGroupCode(autoCode2).orElseThrow();
        assertEquals("ROUND_ROBIN", g2.getStrategy());
        List<AiUpstreamEndpoint> g2Nodes = upstreamEndpointRepository.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(g2.getId());
        assertEquals(1, g2Nodes.size());
        assertEquals("Jenca Gateway Primary (" + autoCode2 + ")", g2Nodes.get(0).getName());

        // Reject unsafe initial node URL scheme
        AdminBulkCreateDispatchGroupsRequest badUrlReq = AdminBulkCreateDispatchGroupsRequest.builder()
                .clusters(List.of(AdminBulkCreateDispatchGroupsRequest.ClusterItem.builder()
                        .groupCode("dg-bad-" + uniq)
                        .name("Bad URL Cluster")
                        .build()))
                .initialNode(AdminBulkCreateDispatchGroupsRequest.InitialNodeTemplate.builder()
                        .endpointUrl("file:///etc/passwd")
                        .build())
                .build();
        assertThrows(IllegalArgumentException.class, () -> adminService.bulkCreateDispatchGroups(badUrlReq));
    }

    @Test
    void bulkUpdateModels_updatesClusterStatusProviderAndClearsCluster() {
        String uniq = UUID.randomUUID().toString().substring(0, 8);

        AdminDispatchGroupRequest gReq1 = new AdminDispatchGroupRequest();
        gReq1.setGroupCode("dg-alpha-" + uniq);
        gReq1.setName("Cluster Alpha");
        AiDispatchGroup clusterAlpha = adminService.saveDispatchGroup(gReq1);

        AdminDispatchGroupRequest gReq2 = new AdminDispatchGroupRequest();
        gReq2.setGroupCode("dg-beta-" + uniq);
        gReq2.setName("Cluster Beta");
        AiDispatchGroup clusterBeta = adminService.saveDispatchGroup(gReq2);

        String model1Id = "bulk/m1-" + uniq;
        String model2Id = "bulk/m2-" + uniq;

        adminService.saveModel(AdminModelRequest.builder()
                .id(model1Id)
                .name("Model One")
                .provider("oldprov")
                .serviceType("IMAGE")
                .capabilities("{\"modes\":[\"t2i\",\"i2i\"]}")
                .isActive(true)
                .isMaintenance(false)
                .dispatchGroupId(clusterAlpha.getId())
                .build());

        adminService.saveModel(AdminModelRequest.builder()
                .id(model2Id)
                .name("Model Two")
                .provider("oldprov")
                .serviceType("VIDEO")
                .capabilities("{\"modes\":[\"t2v\"]}")
                .isActive(false)
                .isMaintenance(false)
                .build());

        AdminBulkUpdateModelsResponse res1 = adminService.bulkUpdateModels(
                AdminBulkUpdateModelsRequest.builder()
                        .modelIds(List.of(model1Id, model2Id, "non-existent-" + uniq))
                        .dispatchGroupId(clusterBeta.getId())
                        .isActive(true)
                        .isMaintenance(true)
                        .provider("jencastudio")
                        .build()
        );

        assertEquals(2, res1.getModelsUpdated());
        assertEquals(1, res1.getModelsNotFound());
        assertEquals(List.of("non-existent-" + uniq), res1.getNotFoundIds());
        assertTrue(res1.getCapabilitiesUpdated() >= 2);

        List<AdminModelResponse> models = adminService.listModels();
        AdminModelResponse listed1 = models.stream().filter(m -> model1Id.equals(m.getId())).findFirst().orElseThrow();
        AdminModelResponse listed2 = models.stream().filter(m -> model2Id.equals(m.getId())).findFirst().orElseThrow();

        assertEquals(clusterBeta.getId(), listed1.getDispatchGroupId());
        assertEquals("jencastudio", listed1.getProvider());
        assertTrue(listed1.getIsActive());
        assertTrue(listed1.getIsMaintenance());

        assertEquals(clusterBeta.getId(), listed2.getDispatchGroupId());
        assertEquals("jencastudio", listed2.getProvider());
        assertTrue(listed2.getIsActive());
        assertTrue(listed2.getIsMaintenance());

        // Clear cluster binding and turn off maintenance on model1 only
        AdminBulkUpdateModelsResponse res2 = adminService.bulkUpdateModels(
                AdminBulkUpdateModelsRequest.builder()
                        .modelIds(List.of(model1Id))
                        .clearDispatchGroup(true)
                        .isMaintenance(false)
                        .build()
        );

        assertEquals(1, res2.getModelsUpdated());
        assertEquals(1, res2.getCapabilitiesUpdated());
        assertTrue(capabilityRepository.findByModelIdAndIsActiveTrue(model1Id).isEmpty());

        AdminModelResponse listed1After = adminService.listModels().stream()
                .filter(m -> model1Id.equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertNull(listed1After.getDispatchGroupId());
        assertFalse(listed1After.getIsMaintenance());
        assertTrue(listed1After.getIsActive()); // kept unchanged
    }

    @Test
    void deleteDispatchGroup_unbindsCapabilitiesAndDeletesAttachedNodesCleanly() {
        String uniq = UUID.randomUUID().toString().substring(0, 8);
        String groupCode = "dg-del-" + uniq;

        AdminBulkCreateDispatchGroupsResponse created = adminService.bulkCreateDispatchGroups(
                AdminBulkCreateDispatchGroupsRequest.builder()
                        .clusters(List.of(
                                AdminBulkCreateDispatchGroupsRequest.ClusterItem.builder()
                                        .groupCode(groupCode)
                                        .name("Deletable Cluster " + uniq)
                                        .build()
                        ))
                        .initialNode(AdminBulkCreateDispatchGroupsRequest.InitialNodeTemplate.builder()
                                .name("Node 1")
                                .endpointUrl("https://api.example.test/v1/render")
                                .build())
                        .build()
        );
        Long groupId = created.getGroups().get(0).getId();

        String modelId = "del-test/model-" + uniq;
        adminService.saveModel(AdminModelRequest.builder()
                .id(modelId)
                .name("Model Attached To Deletable Cluster")
                .provider("jencastudio")
                .serviceType("IMAGE")
                .capabilities("{\"modes\":[\"t2i\",\"i2i\"]}")
                .dispatchGroupId(groupId)
                .build());

        assertFalse(capabilityRepository.findByDispatchGroupId(groupId).isEmpty());

        adminService.deleteDispatchGroup(groupId);

        assertFalse(dispatchGroupRepository.existsById(groupId));
        assertTrue(capabilityRepository.findByDispatchGroupId(groupId).isEmpty());
        assertTrue(upstreamEndpointRepository.findByDispatchGroupIdOrderByPriorityAsc(groupId).isEmpty());

        AdminModelResponse modelAfter = adminService.listModels().stream()
                .filter(m -> modelId.equals(m.getId()))
                .findFirst()
                .orElseThrow();
        assertNull(modelAfter.getDispatchGroupId());
    }

    @Test
    void bulkCreateUpdateDeleteUpstreamEndpointsAndBulkDeleteClustersWorkCleanly() {
        String uniq = UUID.randomUUID().toString().substring(0, 8);
        AdminBulkCreateDispatchGroupsResponse clustersRes = adminService.bulkCreateDispatchGroups(
                AdminBulkCreateDispatchGroupsRequest.builder()
                        .clusters(List.of(
                                AdminBulkCreateDispatchGroupsRequest.ClusterItem.builder()
                                        .groupCode("dg-n1-" + uniq)
                                        .name("Cluster N1 " + uniq)
                                        .build(),
                                AdminBulkCreateDispatchGroupsRequest.ClusterItem.builder()
                                        .groupCode("dg-n2-" + uniq)
                                        .name("Cluster N2 " + uniq)
                                        .build()
                        ))
                        .build()
        );
        Long g1Id = clustersRes.getGroups().get(0).getId();
        Long g2Id = clustersRes.getGroups().get(1).getId();

        // 1. Bulk create node on both clusters
        AdminBulkUpstreamEndpointsResponse createRes = adminService.bulkCreateUpstreamEndpoints(
                AdminBulkCreateUpstreamEndpointsRequest.builder()
                        .dispatchGroupIds(List.of(g1Id, g2Id, 999999L))
                        .name("Jenca Node ({{CLUSTER_CODE}})")
                        .priority(1)
                        .weight(100)
                        .httpMethod("POST")
                        .endpointUrl("https://api.jencastudio.com/v1/jobs")
                        .pollingUrlTemplate("https://api.jencastudio.com/v1/jobs/{task_id}")
                        .mediaUploadUrl("https://api.jencastudio.com/v1/media/upload")
                        .apiKey("sk-initial")
                        .headersTemplate("{\"Authorization\":\"Bearer {{API_KEY}}\"}")
                        .requestBodyTemplate("{\"model\":\"{{MODEL}}\"}")
                        .responseMapping("{\"job_id\":\"id\"}")
                        .isActive(true)
                        .build()
        );
        assertEquals(2, createRes.getNodesCreated());
        assertEquals(1, createRes.getNotFoundCount());

        List<AiUpstreamEndpoint> g1Eps = upstreamEndpointRepository.findByDispatchGroupIdOrderByPriorityAsc(g1Id);
        List<AiUpstreamEndpoint> g2Eps = upstreamEndpointRepository.findByDispatchGroupIdOrderByPriorityAsc(g2Id);
        assertEquals(1, g1Eps.size());
        assertEquals(1, g2Eps.size());
        assertEquals("Jenca Node (dg-n1-" + uniq + ")", g1Eps.get(0).getName());
        assertEquals("https://api.jencastudio.com/v1/media/upload", g1Eps.get(0).getMediaUploadUrl());

        // Simulate degraded node on g1
        g1Eps.get(0).setHealthStatus("DEGRADED");
        g1Eps.get(0).setConsecutiveFailures(4);
        upstreamEndpointRepository.save(g1Eps.get(0));

        // 2. Bulk update both clusters' nodes to synchronous /v1/images + resetHealth
        AdminBulkUpstreamEndpointsResponse updateRes = adminService.bulkUpdateUpstreamEndpoints(
                AdminBulkUpdateUpstreamEndpointsRequest.builder()
                        .dispatchGroupIds(List.of(g1Id, g2Id))
                        .priority(2)
                        .weight(75)
                        .endpointUrl("https://api.jencastudio.com/v1/images")
                        .clearPollingUrl(true)
                        .clearMediaUploadUrl(true)
                        .apiKey("sk-rotated-key")
                        .responseMapping("{\"output_url\":\"images[0]\"}")
                        .isActive(false)
                        .resetHealth(true)
                        .build()
        );
        assertEquals(2, updateRes.getNodesUpdated());

        AiUpstreamEndpoint updated1 = upstreamEndpointRepository.findById(g1Eps.get(0).getId()).orElseThrow();
        AiUpstreamEndpoint updated2 = upstreamEndpointRepository.findById(g2Eps.get(0).getId()).orElseThrow();
        assertEquals("https://api.jencastudio.com/v1/images", updated1.getEndpointUrl());
        assertNull(updated1.getPollingUrlTemplate());
        assertNull(updated1.getMediaUploadUrl());
        assertEquals("sk-rotated-key", updated1.getApiKeyEncrypted());
        assertEquals(2, updated1.getPriority());
        assertEquals(75, updated1.getWeight());
        assertFalse(updated1.getIsActive());
        assertEquals("HEALTHY", updated1.getHealthStatus());
        assertEquals(0, updated1.getConsecutiveFailures());
        assertEquals("https://api.jencastudio.com/v1/images", updated2.getEndpointUrl());

        // 3. Bulk delete specific endpoint by endpointId
        AdminBulkUpstreamEndpointsResponse delEpRes = adminService.bulkDeleteUpstreamEndpoints(
                AdminBulkDeleteUpstreamEndpointsRequest.builder()
                        .endpointIds(List.of(updated1.getId()))
                        .build()
        );
        assertEquals(1, delEpRes.getNodesDeleted());
        assertTrue(upstreamEndpointRepository.findByDispatchGroupIdOrderByPriorityAsc(g1Id).isEmpty());
        assertEquals(1, upstreamEndpointRepository.findByDispatchGroupIdOrderByPriorityAsc(g2Id).size());

        // 4. Bulk delete clusters (with remaining node + attached model)
        adminService.saveModel(AdminModelRequest.builder()
                .id("bulk-del/m-" + uniq)
                .name("Model On g2")
                .provider("jencastudio")
                .serviceType("IMAGE")
                .dispatchGroupId(g2Id)
                .build());

        AdminBulkDeleteDispatchGroupsResponse delClustersRes = adminService.bulkDeleteDispatchGroups(
                AdminBulkDeleteDispatchGroupsRequest.builder()
                        .dispatchGroupIds(List.of(g1Id, g2Id))
                        .build()
        );
        assertEquals(2, delClustersRes.getClustersDeleted());
        assertEquals(1, delClustersRes.getNodesDeleted());
        assertTrue(delClustersRes.getCapabilitiesUnbound() >= 1);
        assertFalse(dispatchGroupRepository.existsById(g1Id));
        assertFalse(dispatchGroupRepository.existsById(g2Id));
    }

    @Test
    void bulkUpdateModels_appliesMarkupToSelectedModelPricingWithCost() {
        String uniq = UUID.randomUUID().toString().substring(0, 8);
        String modelId = "markup/m-" + uniq;
        adminService.saveModel(AdminModelRequest.builder()
                .id(modelId)
                .name("Markup Model")
                .provider("test-provider")
                .serviceType("IMAGE")
                .build());

        adminService.savePricing(AdminPricingRequest.builder()
                .modelId(modelId)
                .capabilityCode("t2i")
                .priceUnit("PER_IMAGE")
                .sellPrice(new java.math.BigDecimal("120"))
                .costPrice(new java.math.BigDecimal("100"))
                .build());
        adminService.savePricing(AdminPricingRequest.builder()
                .modelId(modelId)
                .capabilityCode("t2i")
                .resolution("2k")
                .priceUnit("PER_IMAGE")
                .sellPrice(new java.math.BigDecimal("50"))
                .costPrice(null)
                .build());

        AdminBulkUpdateModelsResponse response = adminService.bulkUpdateModels(
                AdminBulkUpdateModelsRequest.builder()
                        .modelIds(List.of(modelId))
                        .sellPriceMarkup(new java.math.BigDecimal("1.5"))
                        .build());

        assertEquals(1, response.getPricingUpdated());
        List<AiModelPricing> pricing = adminService.listPricing().stream()
                .filter(p -> modelId.equals(p.getModel().getId()))
                .toList();
        assertEquals(new java.math.BigDecimal("150.00"), pricing.stream()
                .filter(p -> p.getCostPrice() != null).findFirst().orElseThrow().getSellPrice());
        assertEquals(new java.math.BigDecimal("50"), pricing.stream()
                .filter(p -> p.getCostPrice() == null).findFirst().orElseThrow().getSellPrice());
    }

    @Test
    void modelAvatarUrl_persistsViaSaveBulkSyncBulkUpdateAndExposesInPublicCatalog() {
        String uniq = UUID.randomUUID().toString().substring(0, 8);
        String m1 = "avatar/m1-" + uniq;
        String m2 = "avatar/m2-" + uniq;

        AdminModelResponse saved = adminService.saveModel(AdminModelRequest.builder()
                .id(m1)
                .name("Model With Avatar")
                .provider("xai")
                .serviceType("IMAGE")
                .avatarUrl("/api/uploads/sample-grok.png")
                .isActive(true)
                .build());
        assertEquals("/api/uploads/sample-grok.png", saved.getAvatarUrl());

        // Bulk sync sets upstream avatar when provided, preserves existing when omitted
        adminService.bulkSyncModels(AdminBulkSyncModelsRequest.builder()
                .models(List.of(
                        UpstreamModelItem.builder()
                                .id(m1)
                                .name("Model With Avatar Updated")
                                .type("image")
                                .build(),
                        UpstreamModelItem.builder()
                                .id(m2)
                                .name("Upstream Avatar Model")
                                .type("video")
                                .avatarUrl("https://cdn.example.test/avatars/m2.webp")
                                .build()
                ))
                .build());

        List<AiModelDto> publicCatalog = aiGatewayService.getCatalog(null);
        AiModelDto pub1 = publicCatalog.stream().filter(m -> m1.equals(m.getId())).findFirst().orElseThrow();
        AiModelDto pub2 = publicCatalog.stream().filter(m -> m2.equals(m.getId())).findFirst().orElseThrow();
        assertEquals("/api/uploads/sample-grok.png", pub1.getAvatarUrl());
        assertEquals("https://cdn.example.test/avatars/m2.webp", pub2.getAvatarUrl());

        // Bulk update overwrites both, then clears m1
        adminService.bulkUpdateModels(AdminBulkUpdateModelsRequest.builder()
                .modelIds(List.of(m1, m2))
                .avatarUrl("/api/uploads/shared-series.png")
                .build());

        assertEquals("/api/uploads/shared-series.png",
                aiGatewayService.getModel(m1).getAvatarUrl());
        assertEquals("/api/uploads/shared-series.png",
                aiGatewayService.getModel(m2).getAvatarUrl());

        adminService.bulkUpdateModels(AdminBulkUpdateModelsRequest.builder()
                .modelIds(List.of(m1))
                .clearAvatarUrl(true)
                .build());
        assertNull(aiGatewayService.getModel(m1).getAvatarUrl());
    }
}
