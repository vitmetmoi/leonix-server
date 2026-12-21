package com.example.myapp.features.admin;

import com.example.myapp.features.admin.dto.*;
import com.example.myapp.features.gateway.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@SpringBootTest
@Transactional
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AdminBulkSyncModelsTest {

    @Autowired
    private AdminService adminService;

    @Autowired
    private AiModelRepository aiModelRepository;

    @Autowired
    private AiCapabilityRepository capabilityRepository;

    @Autowired
    private AiModelPricingRepository pricingRepository;

    @Autowired
    private RestTemplate restTemplate;

    private MockRestServiceServer mockServer;

    @BeforeEach
    void setUp() {
        mockServer = MockRestServiceServer.createServer(restTemplate);
    }

    @Test
    void fetchUpstreamModels_parsesJencaTemplatePayloadAndRejectsUnsafeSchemes() {
        String uniq = UUID.randomUUID().toString().substring(0, 8);
        String imageModelId = "flux-1-schnell-" + uniq;
        String videoModelId = "xai/grok-imagine-video-" + uniq;

        String jencaPayload = """
                {
                  "models": [
                    {
                      "id": "%s",
                      "name": "FLUX.1 Schnell",
                      "type": "image",
                      "caps": {
                        "modes": ["t2i"],
                        "durations": [],
                        "resolutions": ["1k"],
                        "aspectRatios": ["16:9", "1:1"]
                      },
                      "is_active": 1,
                      "is_maintenance": 0
                    },
                    {
                      "id": "%s",
                      "name": "Grok Imagine Video",
                      "type": "video",
                      "caps": {
                        "modes": ["t2v", "i2v"],
                        "durations": ["1s", "5s"],
                        "resolutions": ["480p", "720p"],
                        "aspectRatios": ["16:9", "9:16"]
                      },
                      "is_active": 0,
                      "is_maintenance": 1
                    }
                  ],
                  "pricing": [
                    {
                      "id": 885,
                      "service_type": "image",
                      "model": "%s",
                      "input_mode": null,
                      "duration": null,
                      "resolution": null,
                      "price_unit": "per_image",
                      "sell_price": 98
                    },
                    {
                      "id": 268,
                      "service_type": "video",
                      "model": "%s",
                      "input_mode": "t2v",
                      "duration": "1s",
                      "resolution": "480p",
                      "price_unit": "per_video",
                      "sell_price": 45
                    },
                    {
                      "id": 269,
                      "service_type": "video",
                      "model": "%s",
                      "input_mode": "t2v",
                      "duration": "1s",
                      "resolution": "720p",
                      "price_unit": "per_video",
                      "sell_price": 63
                    }
                  ]
                }
                """.formatted(imageModelId, videoModelId, imageModelId, videoModelId, videoModelId);

        mockServer.expect(requestTo("https://api.jencastudio.com/v1/models"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer test-upstream-token"))
                .andRespond(withSuccess(jencaPayload, MediaType.APPLICATION_JSON));

        AdminUpstreamFetchResponse fetched = adminService.fetchUpstreamModels(
                AdminUpstreamFetchRequest.builder()
                        .url("https://api.jencastudio.com/v1/models")
                        .apiKey("test-upstream-token")
                        .build()
        );

        mockServer.verify();
        assertEquals(2, fetched.getModelsCount());
        assertEquals(3, fetched.getPricingCount());
        assertEquals(2, fetched.getNewModelsCount());
        assertEquals(0, fetched.getExistingModelsCount());
        assertEquals(1, fetched.getModelsByType().get("IMAGE"));
        assertEquals(1, fetched.getModelsByType().get("VIDEO"));

        assertThrows(IllegalArgumentException.class, () ->
                adminService.fetchUpstreamModels(AdminUpstreamFetchRequest.builder()
                        .url("file:///etc/passwd")
                        .build()));
    }

    @Test
    void bulkSyncModels_createsUpdatesCapsPricingAndListModelsPricingCounts() throws Exception {
        String uniq = UUID.randomUUID().toString().substring(0, 8);
        AdminDispatchGroupRequest groupReq = new AdminDispatchGroupRequest();
        groupReq.setGroupCode("dg-bulk-" + uniq);
        groupReq.setName("Jenca Upstream Cluster");
        groupReq.setStrategy("PRIORITY_FAILOVER");
        AiDispatchGroup group = adminService.saveDispatchGroup(groupReq);

        String imageModelId = "flux-1-schnell-" + uniq;
        String videoModelId = "xai/grok-imagine-video-" + uniq;

        String jencaPayload = """
                {
                  "models": [
                    {
                      "id": "%s",
                      "name": "FLUX.1 Schnell",
                      "type": "image",
                      "caps": {"modes": ["t2i"], "resolutions": ["1k"], "aspectRatios": ["16:9", "1:1"]},
                      "is_active": 1,
                      "is_maintenance": 0
                    },
                    {
                      "id": "%s",
                      "name": "Grok Imagine Video",
                      "type": "video",
                      "caps": {"modes": ["t2v", "i2v"], "durations": ["1s", "5s"], "resolutions": ["480p", "720p"]},
                      "is_active": 0,
                      "is_maintenance": 1
                    }
                  ],
                  "pricing": [
                    {
                      "id": 885,
                      "service_type": "image",
                      "model": "%s",
                      "input_mode": null,
                      "duration": null,
                      "resolution": null,
                      "price_unit": "per_image",
                      "sell_price": 100
                    },
                    {
                      "id": 268,
                      "service_type": "video",
                      "model": "%s",
                      "input_mode": "t2v",
                      "duration": "1s",
                      "resolution": "480p",
                      "price_unit": "per_video",
                      "sell_price": 50
                    }
                  ]
                }
                """.formatted(imageModelId, videoModelId, imageModelId, videoModelId);

        mockServer.expect(requestTo("https://api.jencastudio.com/v1/models"))
                .andRespond(withSuccess(jencaPayload, MediaType.APPLICATION_JSON));

        AdminUpstreamFetchResponse fetched = adminService.fetchUpstreamModels(
                AdminUpstreamFetchRequest.builder().url("https://api.jencastudio.com/v1/models").build()
        );

        AdminBulkSyncModelsResponse createRes = adminService.bulkSyncModels(
                AdminBulkSyncModelsRequest.builder()
                        .models(fetched.getModels())
                        .pricing(fetched.getPricing())
                        .defaultProvider("jencastudio")
                        .defaultDispatchGroupId(group.getId())
                        .sellPriceMultiplier(new BigDecimal("1.20"))
                        .storeUpstreamSellAsCostPrice(true)
                        .updateExistingModels(true)
                        .updateExistingPricing(true)
                        .replaceModelPricing(false)
                        .build()
        );

        assertEquals(2, createRes.getModelsCreated());
        assertEquals(0, createRes.getModelsUpdated());
        assertEquals(2, createRes.getPricingCreated());
        assertEquals(0, createRes.getPricingUpdated());
        assertEquals(3, createRes.getCapabilitiesSynced()); // t2i + t2v + i2v

        AiModel imageModel = aiModelRepository.findById(imageModelId).orElseThrow();
        assertEquals("jencastudio", imageModel.getProvider());
        assertEquals("IMAGE", imageModel.getServiceType());
        assertTrue(imageModel.getIsActive());
        assertFalse(imageModel.getIsMaintenance());

        AiModel videoModel = aiModelRepository.findById(videoModelId).orElseThrow();
        assertEquals("xai", videoModel.getProvider());
        assertEquals("VIDEO", videoModel.getServiceType());
        assertFalse(videoModel.getIsActive());
        assertTrue(videoModel.getIsMaintenance());

        List<AiModelPricing> imagePrices = pricingRepository.findByModelId(imageModelId);
        assertEquals(1, imagePrices.size());
        assertEquals("t2i", imagePrices.get(0).getCapabilityCode());
        assertEquals("PER_IMAGE", imagePrices.get(0).getPriceUnit());
        assertEquals(0, new BigDecimal("120.0000").compareTo(imagePrices.get(0).getSellPrice()));
        assertEquals(0, new BigDecimal("100.0000").compareTo(imagePrices.get(0).getCostPrice()));

        List<AiCapability> videoCaps = capabilityRepository.findAll().stream()
                .filter(c -> c.getModel() != null && videoModelId.equals(c.getModel().getId()))
                .toList();
        assertEquals(2, videoCaps.size());
        assertTrue(videoCaps.stream().allMatch(c -> c.getDispatchGroup() != null && group.getId().equals(c.getDispatchGroup().getId())));

        List<AdminModelResponse> listed = adminService.listModels();
        AdminModelResponse listedImage = listed.stream().filter(m -> imageModelId.equals(m.getId())).findFirst().orElseThrow();
        assertEquals(1, listedImage.getPricingCount());
        assertEquals(group.getId(), listedImage.getDispatchGroupId());

        // Second sync updates existing rows idempotently and supports replaceModelPricing
        fetched.getPricing().get(0).setSellPrice(new BigDecimal("150"));
        AdminBulkSyncModelsResponse updateRes = adminService.bulkSyncModels(
                AdminBulkSyncModelsRequest.builder()
                        .models(fetched.getModels())
                        .pricing(List.of(fetched.getPricing().get(0)))
                        .sellPriceMultiplier(BigDecimal.ONE)
                        .storeUpstreamSellAsCostPrice(true)
                        .updateExistingModels(true)
                        .updateExistingPricing(true)
                        .replaceModelPricing(true)
                        .build()
        );

        assertEquals(0, updateRes.getModelsCreated());
        assertEquals(2, updateRes.getModelsUpdated());
        assertEquals(1, updateRes.getPricingCreated());

        List<AiModelPricing> updatedImagePrices = pricingRepository.findByModelId(imageModelId);
        assertEquals(1, updatedImagePrices.size());
        assertEquals(0, new BigDecimal("150.0000").compareTo(updatedImagePrices.get(0).getSellPrice()));
        assertEquals(0, new BigDecimal("150.0000").compareTo(updatedImagePrices.get(0).getCostPrice()));
    }
}
