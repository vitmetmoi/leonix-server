package com.example.myapp.features.script;

import com.example.myapp.features.admin.AdminService;
import com.example.myapp.features.admin.dto.AdminDispatchGroupRequest;
import com.example.myapp.features.admin.dto.AdminModelRequest;
import com.example.myapp.features.admin.dto.AdminUpstreamEndpointRequest;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.auth.UserRepository;
import com.example.myapp.features.requestaudit.AiRequestHistory;
import com.example.myapp.features.requestaudit.AiRequestHistoryRepository;
import com.example.myapp.features.script.dto.AdminScriptConfigRequest;
import com.example.myapp.features.script.dto.ScriptGenerateRequest;
import com.example.myapp.features.script.dto.ScriptUpdateRequest;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletRepository;
import com.example.myapp.features.wallet.WalletService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@SpringBootTest
class ScriptServiceIntegrationTest {

    @Autowired
    private ScriptService scriptService;

    @Autowired
    private AdminService adminService;

    @Autowired
    private ScriptHistoryRepository scriptHistoryRepository;

    @Autowired
    private AiRequestHistoryRepository aiRequestHistoryRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private WalletService walletService;

    @Autowired
    private RestTemplate restTemplate;

    private MockRestServiceServer mockServer;
    private User testUser;
    private String scriptModelId;

    @BeforeEach
    void setUp() {
        mockServer = MockRestServiceServer.createServer(restTemplate);

        testUser = userRepository.save(User.builder()
                .email("script-tester-" + UUID.randomUUID() + "@leonix.ai")
                .password("encoded")
                .fullName("Script Tester")
                .role("USER")
                .build());
        Wallet w = walletService.getOrCreateWallet(testUser);
        w.setBalance(new BigDecimal("10000.00"));
        w.setReserved(BigDecimal.ZERO);
        walletRepository.save(w);

        String uniq = UUID.randomUUID().toString().substring(0, 8);
        AdminDispatchGroupRequest groupReq = new AdminDispatchGroupRequest();
        groupReq.setGroupCode("dg-script-test-" + uniq);
        groupReq.setName("Test Script LLM Cluster");
        groupReq.setStrategy("PRIORITY_FAILOVER");
        var group = adminService.saveDispatchGroup(groupReq);

        AdminUpstreamEndpointRequest epReq = new AdminUpstreamEndpointRequest();
        epReq.setDispatchGroupId(group.getId());
        epReq.setName("Test Script LLM Node");
        epReq.setPriority(1);
        epReq.setWeight(100);
        epReq.setEndpointUrl("https://api.script-test.local/v1/chat/completions");
        epReq.setHttpMethod("POST");
        epReq.setHeadersTemplate("{\"Authorization\": \"Bearer {{API_KEY}}\", \"Content-Type\": \"application/json\"}");
        epReq.setApiKey("sk-script-test-key");
        epReq.setRequestBodyTemplate("{\"model\": \"{{MODEL}}\", \"messages\": [{\"role\": \"system\", \"content\": \"{{SYSTEM_PROMPT}}\"}, {\"role\": \"user\", \"content\": \"{{PROMPT}}\"}], \"temperature\": {{TEMPERATURE}}, \"max_tokens\": {{MAX_TOKENS}}}");
        epReq.setResponseMapping("{\"output_text\": \"choices[0].message.content\"}");
        epReq.setIsActive(true);
        adminService.saveUpstreamEndpoint(epReq);

        scriptModelId = "script/test-model-" + uniq;
        adminService.saveModel(AdminModelRequest.builder()
                .id(scriptModelId)
                .name("Test Script Model")
                .provider("openai")
                .serviceType("SCRIPT")
                .dispatchGroupId(group.getId())
                .isActive(true)
                .isMaintenance(false)
                .build());

        scriptService.updateAdminConfig(AdminScriptConfigRequest.builder()
                .modelId(scriptModelId)
                .costCredits(new BigDecimal("2000.00"))
                .temperature(0.7)
                .maxTokens(2048)
                .timeoutMs(30000)
                .isActive(true)
                .build());
    }

    @Test
    void rejectsUnknownModelIdNotInAiModelsCatalog() {
        assertThrows(IllegalArgumentException.class, () ->
                scriptService.updateAdminConfig(AdminScriptConfigRequest.builder()
                        .modelId("non-existent/model-xyz")
                        .costCredits(new BigDecimal("2000.00"))
                        .build()));
    }

    @Test
    void publicConfigExposesSelectedGatewayModelAndSanitizesPrompts() {
        var publicCfg = scriptService.getPublicConfig();
        assertEquals(scriptModelId, publicCfg.getModelId());
        assertEquals(0, new BigDecimal("2000.00").compareTo(publicCfg.getCostCredits()));
        assertTrue(publicCfg.getStyles().stream().anyMatch(s -> "mature-truth".equals(s.getId())));
        assertTrue(publicCfg.getStyles().stream().allMatch(s -> s.getSystemPrompt() == null));

        var adminCfg = scriptService.getAdminConfig();
        assertTrue(Boolean.TRUE.equals(adminCfg.getModelExists()));
        assertEquals("Test Script LLM Cluster", adminCfg.getDispatchGroupName());
        assertEquals(1, adminCfg.getActiveUpstreamsCount());
    }

    @Test
    void generatesScriptViaGatewayModelSettlesCreditsAndSupportsInlineEdit() {
        String upstreamJson = """
                {
                  "choices": [
                    {
                      "message": {
                        "content": "{\\"title\\": \\"Liều thuốc mang tên tử tế\\", \\"script\\": \\"Câu mở đầu đánh thẳng vào sự thật.\\n\\nĐoạn thứ hai phân tích sâu sắc.\\"}"
                      }
                    }
                  ]
                }
                """;
        mockServer.expect(requestTo("https://api.script-test.local/v1/chat/completions"))
                .andRespond(withSuccess(upstreamJson, MediaType.APPLICATION_JSON));

        var result = scriptService.generateScript(testUser, ScriptGenerateRequest.builder()
                .story("Tại sao sự tử tế vô điều kiện lại là liều thuốc độc?")
                .narrationStyle("mature-truth")
                .language("vi")
                .build());

        mockServer.verify();
        assertEquals("COMPLETED", result.getStatus());
        assertEquals(scriptModelId, result.getModelId());
        assertEquals("Liều thuốc mang tên tử tế", result.getTitle());
        assertFalse(result.getRefunded());
        assertEquals(0, new BigDecimal("8000.00").compareTo(result.getAvailableBalance()));
        assertTrue(result.getWordCount() > 0);

        var historyList = scriptService.getUserHistory(testUser, 10);
        assertEquals(1, historyList.size());
        assertEquals(result.getRequestUuid(), historyList.get(0).getRequestUuid());

        AiRequestHistory auditHistory = aiRequestHistoryRepository.findByJobUuid(result.getRequestUuid()).orElseThrow();
        assertEquals(scriptModelId, auditHistory.getModelId());
        assertEquals("SCRIPT", auditHistory.getServiceType());
        assertEquals("mature-truth", auditHistory.getInputMode());
        assertEquals("POST", auditHistory.getHttpMethod());
        assertEquals("Test Script LLM Node", auditHistory.getUpstreamName());
        assertEquals("https://api.script-test.local/v1/chat/completions", auditHistory.getUpstreamEndpoint());
        assertEquals("sk-s****-key", auditHistory.getApiKeyMasked());
        assertNotNull(auditHistory.getRequestParams());
        assertTrue(auditHistory.getRequestParams().contains("mature-truth"));
        assertNotNull(auditHistory.getRequestBody());
        assertTrue(auditHistory.getRequestBody().contains(scriptModelId));
        assertNotNull(auditHistory.getUpstreamResponse());
        assertTrue(auditHistory.getUpstreamResponse().contains("Liều thuốc mang tên tử tế"));

        var edited = scriptService.updateUserScript(testUser, result.getRequestUuid(), ScriptUpdateRequest.builder()
                .title("Tiêu đề đã sửa")
                .script("Nội dung đã sửa lại ngắn gọn.")
                .build());
        assertEquals("Tiêu đề đã sửa", edited.getTitle());
        assertEquals(7, edited.getWordCount());
    }

    @Test
    void refundsCreditsAndRecordsFailedHistoryWhenGatewayUpstreamFails() {
        mockServer.expect(requestTo("https://api.script-test.local/v1/chat/completions"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .body("{\"error\":{\"message\":\"Rate limit exceeded\"}}")
                        .contentType(MediaType.APPLICATION_JSON));

        var result = scriptService.generateScript(testUser, ScriptGenerateRequest.builder()
                .story("Một câu chuyện kiểm thử hoàn tiền khi lỗi.")
                .narrationStyle("why-explainer")
                .language("vi")
                .build());

        mockServer.verify();
        assertEquals("FAILED", result.getStatus());
        assertEquals("Could not generate the script. Please try again later. Any applicable credits have been refunded.", result.getErrorMessage());
        assertTrue(result.getRefunded());
        assertEquals(0, new BigDecimal("10000.00").compareTo(result.getAvailableBalance()));

        var persisted = scriptHistoryRepository.findByRequestUuid(result.getRequestUuid()).orElseThrow();
        assertEquals("FAILED", persisted.getStatus());
        assertTrue(persisted.getRefunded());
        assertTrue(persisted.getErrorMessage().contains("Rate limit exceeded"));
    }
}
