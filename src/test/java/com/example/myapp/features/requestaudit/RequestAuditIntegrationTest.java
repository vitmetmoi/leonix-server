package com.example.myapp.features.requestaudit;

import com.example.myapp.config.jwt.JwtUtils;
import com.example.myapp.features.admin.AdminService;
import com.example.myapp.features.admin.dto.AdminDispatchGroupRequest;
import com.example.myapp.features.admin.dto.AdminModelRequest;
import com.example.myapp.features.admin.dto.AdminPricingRequest;
import com.example.myapp.features.admin.dto.AdminUpstreamEndpointRequest;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.auth.UserRepository;
import com.example.myapp.features.generator.AiJob;
import com.example.myapp.features.generator.AiJobPollingScheduler;
import com.example.myapp.features.generator.AiJobRepository;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletRepository;
import com.example.myapp.features.wallet.WalletService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "app.upload.dir=${java.io.tmpdir}/leonix-request-audit-test-uploads")
class RequestAuditIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AdminService adminService;
    @Autowired private UserRepository userRepository;
    @Autowired private WalletService walletService;
    @Autowired private WalletRepository walletRepository;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private RestTemplate restTemplate;
    @Autowired private AiRequestHistoryRepository historyRepository;
    @Autowired private AiJobRepository aiJobRepository;
    @Autowired private AiJobPollingScheduler pollingScheduler;

    private final ObjectMapper mapper = new ObjectMapper();
    private MockRestServiceServer mockServer;
    private User adminUser;
    private String jwtToken;

    @BeforeEach
    void setUp() {
        mockServer = MockRestServiceServer.createServer(restTemplate);
        String uniq = UUID.randomUUID().toString().substring(0, 8);
        adminUser = userRepository.save(User.builder()
                .email("audit-admin-" + uniq + "@leonix.test")
                .password("$2a$10$dummyHashedPassword000000000000000000000000000000")
                .fullName("Audit Admin")
                .role("ROLE_ADMIN")
                .status("ACTIVE")
                .build());
        Wallet wallet = walletService.getOrCreateWallet(adminUser);
        wallet.setBalance(new BigDecimal("100000.00"));
        wallet.setReserved(BigDecimal.ZERO);
        walletRepository.save(wallet);
        jwtToken = jwtUtils.generateToken(adminUser.getEmail(), Map.of("role", "ADMIN", "tokenVersion", adminUser.getTokenVersion(), "userId", adminUser.getId()));
    }

    private void addPricing(String modelId, String capability, String resolution, String duration) {
        adminService.savePricing(AdminPricingRequest.builder()
                .modelId(modelId)
                .capabilityCode(capability)
                .resolution(resolution)
                .duration(duration)
                .priceUnit("PER_CALL")
                .sellPrice(new BigDecimal("10.00"))
                .costPrice(new BigDecimal("1.00"))
                .build());
    }

    @Test
    void syncImageJobRecordsAndExposesRequestDetailsInAdminHistoryApi() throws Exception {
        String uniq = UUID.randomUUID().toString().substring(0, 8);
        var groupReq = new AdminDispatchGroupRequest();
        groupReq.setGroupCode("dg-audit-img-" + uniq);
        groupReq.setName("Audit Image Cluster");
        var group = adminService.saveDispatchGroup(groupReq);

        var epReq = new AdminUpstreamEndpointRequest();
        epReq.setDispatchGroupId(group.getId());
        epReq.setName("Sync Image Node " + uniq);
        epReq.setPriority(1);
        epReq.setWeight(100);
        epReq.setEndpointUrl("https://api.audit-img.test/v1/images?key=sk-test-img-123456");
        epReq.setHttpMethod("POST");
        epReq.setHeadersTemplate("{\"Authorization\":\"Bearer {{API_KEY}}\",\"Content-Type\":\"application/json\"}");
        epReq.setApiKey("sk-test-img-123456");
        epReq.setRequestBodyTemplate("{\"model\":\"{{MODEL}}\",\"prompt\":\"{{PROMPT}}\",\"mode\":\"{{MODE}}\",\"resolution\":\"{{RESOLUTION}}\"}");
        epReq.setResponseMapping("{\"output_url\":\"images[0]\"}");
        epReq.setIsActive(true);
        adminService.saveUpstreamEndpoint(epReq);

        String modelId = "audit/image-model-" + uniq;
        adminService.saveModel(AdminModelRequest.builder()
                .id(modelId)
                .name("Audit Image Model")
                .provider("google")
                .serviceType("IMAGE")
                .dispatchGroupId(group.getId())
                .isActive(true)
                .isMaintenance(false)
                .build());
        addPricing(modelId, "t2i", "1k", null);

        mockServer.expect(requestTo("https://api.audit-img.test/v1/images?key=sk-test-img-123456"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"images\":[\"https://cdn.audit-img.test/out.png\"]}", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://cdn.audit-img.test/out.png"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(new byte[]{1, 2, 3, 4}, MediaType.IMAGE_PNG));

        MvcResult createRes = mockMvc.perform(post("/jobs/image")
                        .header("Authorization", "Bearer " + jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "model": "%s",
                                  "mode": "t2i",
                                  "prompt": "Neon product studio photo",
                                  "resolution": "1k",
                                  "aspectRatio": "1:1"
                                }
                                """.formatted(modelId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.jobUuid").exists())
                .andReturn();

        mockServer.verify();

        JsonNode createdJson = mapper.readTree(createRes.getResponse().getContentAsString());
        String jobUuid = createdJson.path("data").path("jobUuid").asText();

        AiRequestHistory saved = historyRepository.findByJobUuid(jobUuid).orElseThrow();
        assertEquals(modelId, saved.getModelId());
        assertEquals("POST /jobs/image", saved.getRequestEndpoint());
        assertEquals("POST", saved.getHttpMethod());
        assertEquals("Sync Image Node " + uniq, saved.getUpstreamName());
        assertEquals("https://api.audit-img.test/v1/images?key=sk-t****3456", saved.getUpstreamEndpoint());
        assertEquals("sk-t****3456", saved.getApiKeyMasked());
        assertNotNull(saved.getRequestParams());
        assertTrue(saved.getRequestParams().contains("Neon product studio photo"));
        assertNotNull(saved.getRequestBody());
        assertTrue(saved.getRequestBody().contains(modelId));
        assertNotNull(saved.getUpstreamResponse());
        assertTrue(saved.getUpstreamResponse().contains("cdn.audit-img.test/out.png"));

        mockMvc.perform(get("/admin/request-audit/history")
                        .header("Authorization", "Bearer " + jwtToken)
                        .param("query", jobUuid)
                        .param("serviceType", "IMAGE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.content[0].jobUuid").value(jobUuid))
                .andExpect(jsonPath("$.data.content[0].modelId").value(modelId))
                .andExpect(jsonPath("$.data.content[0].requestEndpoint").value("POST /jobs/image"))
                .andExpect(jsonPath("$.data.content[0].upstreamEndpoint").value("https://api.audit-img.test/v1/images?key=sk-t****3456"))
                .andExpect(jsonPath("$.data.content[0].requestParams", containsString("Neon product studio photo")))
                .andExpect(jsonPath("$.data.content[0].requestBody", containsString(modelId)))
                .andExpect(jsonPath("$.data.content[0].upstreamResponse", containsString("cdn.audit-img.test/out.png")));

        mockMvc.perform(get("/admin/request-audit/history/" + saved.getId())
                        .header("Authorization", "Bearer " + jwtToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(saved.getId()))
                .andExpect(jsonPath("$.data.apiKeyMasked").value("sk-t****3456"));
    }

    @Test
    void asyncVideoJobRetainsDispatchDetailsAndMergesPollResponseOnCompletion() throws Exception {
        String uniq = UUID.randomUUID().toString().substring(0, 8);
        var groupReq = new AdminDispatchGroupRequest();
        groupReq.setGroupCode("dg-audit-vid-" + uniq);
        groupReq.setName("Audit Video Cluster");
        var group = adminService.saveDispatchGroup(groupReq);

        var epReq = new AdminUpstreamEndpointRequest();
        epReq.setDispatchGroupId(group.getId());
        epReq.setName("Async Video Node " + uniq);
        epReq.setPriority(1);
        epReq.setWeight(100);
        epReq.setEndpointUrl("https://api.audit-vid.test/v1/videos");
        epReq.setPollingUrlTemplate("https://api.audit-vid.test/v1/videos/{{TASK_ID}}");
        epReq.setHttpMethod("POST");
        epReq.setHeadersTemplate("{\"Authorization\":\"Bearer {{API_KEY}}\",\"Content-Type\":\"application/json\"}");
        epReq.setApiKey("sk-video-secret-9999");
        epReq.setRequestBodyTemplate("{\"model\":\"{{MODEL}}\",\"prompt\":\"{{PROMPT}}\",\"duration\":\"{{DURATION}}\"}");
        epReq.setResponseMapping("{\"job_id\":\"taskId\",\"status\":\"status\"}");
        epReq.setPollResponseMapping("{\"status\":\"status\",\"output_url\":\"videoUrl\"}");
        epReq.setIsActive(true);
        adminService.saveUpstreamEndpoint(epReq);

        String modelId = "audit/video-model-" + uniq;
        adminService.saveModel(AdminModelRequest.builder()
                .id(modelId)
                .name("Audit Video Model")
                .provider("xai")
                .serviceType("VIDEO")
                .dispatchGroupId(group.getId())
                .isActive(true)
                .isMaintenance(false)
                .build());
        addPricing(modelId, "t2v", "720p", "8s");

        mockServer.expect(requestTo("https://api.audit-vid.test/v1/videos"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"taskId\":\"wk_async_100\",\"status\":\"QUEUED\"}", MediaType.APPLICATION_JSON));

        MvcResult createRes = mockMvc.perform(post("/jobs/video")
                        .header("Authorization", "Bearer " + jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "model": "%s",
                                  "mode": "t2v",
                                  "prompt": "Slow dolly shot over mountains",
                                  "duration": "8s",
                                  "resolution": "720p",
                                  "aspectRatio": "16:9"
                                }
                                """.formatted(modelId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PROCESSING"))
                .andReturn();

        mockServer.verify();
        mockServer.reset();

        String jobUuid = mapper.readTree(createRes.getResponse().getContentAsString())
                .path("data").path("jobUuid").asText();
        assertTrue(historyRepository.findByJobUuid(jobUuid).isEmpty());

        mockServer.expect(requestTo("https://api.audit-vid.test/v1/videos/wk_async_100"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"status\":\"COMPLETED\",\"videoUrl\":\"https://cdn.audit-vid.test/clip.mp4\"}", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://cdn.audit-vid.test/clip.mp4"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(new byte[]{5, 6, 7, 8}, MediaType.APPLICATION_OCTET_STREAM));

        pollingScheduler.pollJobByUuid(jobUuid);
        mockServer.verify();

        AiRequestHistory history = historyRepository.findByJobUuid(jobUuid).orElseThrow();
        assertEquals("POST /jobs/video", history.getRequestEndpoint());
        assertEquals("https://api.audit-vid.test/v1/videos", history.getUpstreamEndpoint());
        assertEquals("Async Video Node " + uniq, history.getUpstreamName());
        assertEquals("wk_async_100", history.getWorkerTaskId());
        assertEquals("sk-v****9999", history.getApiKeyMasked());
        assertTrue(history.getRequestParams().contains("Slow dolly shot over mountains"));
        assertTrue(history.getRequestBody().contains("Slow dolly shot over mountains"));
        assertTrue(history.getUpstreamResponse().contains("dispatch"));
        assertTrue(history.getUpstreamResponse().contains("poll"));
        assertTrue(history.getUpstreamResponse().contains("wk_async_100"));
        assertTrue(history.getUpstreamResponse().contains("cdn.audit-vid.test/clip.mp4"));
    }

    @Test
    void enrichesLegacyHistoryRowsFromLinkedAiJobAndUpstreamEndpoint() throws Exception {
        String uniq = UUID.randomUUID().toString().substring(0, 8);
        var groupReq = new AdminDispatchGroupRequest();
        groupReq.setGroupCode("dg-legacy-" + uniq);
        groupReq.setName("Legacy Cluster");
        var group = adminService.saveDispatchGroup(groupReq);

        var epReq = new AdminUpstreamEndpointRequest();
        epReq.setDispatchGroupId(group.getId());
        epReq.setName("Legacy Node " + uniq);
        epReq.setPriority(1);
        epReq.setWeight(100);
        epReq.setEndpointUrl("https://api.legacy.test/v1/gen");
        epReq.setHttpMethod("POST");
        epReq.setHeadersTemplate("{}");
        epReq.setApiKey("sk-legacy-123456");
        epReq.setRequestBodyTemplate("{}");
        epReq.setResponseMapping("{}");
        epReq.setIsActive(true);
        var savedEp = adminService.saveUpstreamEndpoint(epReq);

        String modelId = "legacy/model-" + uniq;
        adminService.saveModel(AdminModelRequest.builder()
                .id(modelId)
                .name("Legacy Model")
                .provider("xai")
                .serviceType("VIDEO")
                .dispatchGroupId(group.getId())
                .isActive(true)
                .isMaintenance(false)
                .build());
        addPricing(modelId, "t2v", "720p", "5s");

        String legacyJobUuid = "job_legacy_" + uniq;
        // Persist a linked AiJob directly without audit columns, plus a legacy AiRequestHistory row
        AiJob legacyJob = aiJobRepository.save(AiJob.builder()
                .jobUuid(legacyJobUuid)
                .user(adminUser)
                .model(com.example.myapp.features.gateway.AiModel.builder().id(modelId).build())
                .serviceType("VIDEO")
                .inputMode("t2v")
                .prompt("Legacy sunset prompt")
                .params("{\"duration\":\"5s\",\"resolution\":\"720p\"}")
                .status("COMPLETED")
                .progress(100)
                .costCredits(new BigDecimal("100.00"))
                .workerTaskId("wk_legacy_1")
                .upstreamEndpointId(savedEp.getId())
                .build());

        AiRequestHistory legacyHistory = historyRepository.save(AiRequestHistory.builder()
                .jobUuid(legacyJob.getJobUuid())
                .userEmail(adminUser.getEmail())
                .modelId(modelId)
                .serviceType("VIDEO")
                .upstreamEndpointId(savedEp.getId())
                .status("COMPLETED")
                .durationMs(1200L)
                .costCredits(new BigDecimal("100.00"))
                .createdAt(LocalDateTime.now().minusSeconds(2))
                .completedAt(LocalDateTime.now())
                .build());

        mockMvc.perform(get("/admin/request-audit/history/" + legacyHistory.getId())
                        .header("Authorization", "Bearer " + jwtToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.inputMode").value("t2v"))
                .andExpect(jsonPath("$.data.workerTaskId").value("wk_legacy_1"))
                .andExpect(jsonPath("$.data.upstreamName").value("Legacy Node " + uniq))
                .andExpect(jsonPath("$.data.upstreamEndpoint").value("https://api.legacy.test/v1/gen"))
                .andExpect(jsonPath("$.data.httpMethod").value("POST"))
                .andExpect(jsonPath("$.data.apiKeyMasked").value("sk-l****3456"))
                .andExpect(jsonPath("$.data.requestParams", containsString("Legacy sunset prompt")));
    }
}
