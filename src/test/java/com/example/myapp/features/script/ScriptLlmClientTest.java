package com.example.myapp.features.script;

import com.example.myapp.features.gateway.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ScriptLlmClientTest {

    @Test
    void dispatchesThroughGatewayModelAndFailsOverToBackupUpstream() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.createServer(restTemplate);

        AiModelRepository modelRepo = mock(AiModelRepository.class);
        AiCapabilityRepository capRepo = mock(AiCapabilityRepository.class);
        AiUpstreamEndpointRepository upstreamRepo = mock(AiUpstreamEndpointRepository.class);
        UpstreamHttpUtil httpUtil = new UpstreamHttpUtil(restTemplate);

        ScriptLlmClient client = new ScriptLlmClient(restTemplate, modelRepo, capRepo, upstreamRepo, httpUtil);

        AiDispatchGroup dg = AiDispatchGroup.builder().id(10L).groupCode("dg-script").name("Script Cluster").build();
        AiModel model = AiModel.builder()
                .id("gpt-4o-mini")
                .name("GPT-4o mini")
                .provider("openai")
                .serviceType("SCRIPT")
                .isActive(true)
                .isMaintenance(false)
                .build();
        AiCapability cap = AiCapability.builder()
                .id(1L)
                .model(model)
                .capabilityCode("script")
                .name("Script")
                .dispatchGroup(dg)
                .isActive(true)
                .build();

        AiUpstreamEndpoint primary = AiUpstreamEndpoint.builder()
                .id(100L)
                .dispatchGroup(dg)
                .name("Primary OpenAI Node")
                .priority(1)
                .endpointUrl("https://primary.example.test/v1/chat/completions")
                .httpMethod("POST")
                .headersTemplate("{\"Authorization\": \"Bearer {{API_KEY}}\", \"Content-Type\": \"application/json\"}")
                .apiKeyEncrypted("sk-primary-1")
                .requestBodyTemplate("{\"model\": \"{{MODEL}}\", \"messages\": [{\"role\": \"system\", \"content\": \"{{SYSTEM_PROMPT}}\"}, {\"role\": \"user\", \"content\": \"{{PROMPT}}\"}], \"temperature\": {{TEMPERATURE}}}")
                .responseMapping("{\"output_text\": \"choices[0].message.content\"}")
                .isActive(true)
                .healthStatus("HEALTHY")
                .consecutiveFailures(0)
                .build();

        AiUpstreamEndpoint backup = AiUpstreamEndpoint.builder()
                .id(101L)
                .dispatchGroup(dg)
                .name("Backup Gemini Node")
                .priority(2)
                .endpointUrl("https://backup.example.test/v1beta/models/{{MODEL}}:generateContent")
                .httpMethod("POST")
                .headersTemplate("{\"x-goog-api-key\": \"{{API_KEY}}\", \"Content-Type\": \"application/json\"}")
                .apiKeyEncrypted("AIza-backup-2")
                .requestBodyTemplate("{\"systemInstruction\": {\"parts\": [{\"text\": \"{{SYSTEM_PROMPT}}\"}]}, \"contents\": [{\"role\": \"user\", \"parts\": [{\"text\": \"{{PROMPT}}\"}]}]}")
                .responseMapping("{\"output_text\": \"candidates[0].content.parts[0].text\"}")
                .isActive(true)
                .healthStatus("HEALTHY")
                .consecutiveFailures(0)
                .build();

        when(modelRepo.findById("gpt-4o-mini")).thenReturn(Optional.of(model));
        when(capRepo.findByModelIdAndIsActiveTrue("gpt-4o-mini")).thenReturn(List.of(cap));
        when(upstreamRepo.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(10L)).thenReturn(List.of(primary, backup));
        when(upstreamRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ScriptConfig config = ScriptConfig.builder()
                .modelId("gpt-4o-mini")
                .temperature(0.75)
                .maxTokens(2048)
                .build();

        server.expect(requestTo("https://primary.example.test/v1/chat/completions"))
                .andExpect(header("Authorization", "Bearer sk-primary-1"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).body("{\"error\":{\"message\":\"Rate limit\"}}").contentType(MediaType.APPLICATION_JSON));

        String backupResponse = """
                {
                  "candidates": [
                    {
                      "content": {
                        "parts": [
                          {
                            "text": "```json\\n{\\"title\\": \\"Nghịch lý năng suất\\", \\"script\\": \\"Mở đầu bằng nghịch lý.\\n\\nLời giải rõ ràng.\\"}\\n```"
                          }
                        ]
                      },
                      "groundingMetadata": {
                        "groundingChunks": [
                          {
                            "web": {
                              "title": "Nghiên cứu tâm lý",
                              "uri": "https://example.org/psychology"
                            }
                          }
                        ]
                      }
                    }
                  ]
                }
                """;

        server.expect(requestTo("https://backup.example.test/v1beta/models/gpt-4o-mini:generateContent"))
                .andExpect(header("x-goog-api-key", "AIza-backup-2"))
                .andRespond(withSuccess(backupResponse, MediaType.APPLICATION_JSON));

        // Verify quotes and newlines inside story/system prompt remain JSON-safe during template escaping
        var result = client.generate(config, "SYSTEM\n\"Rule\"", "Câu chuyện có \"dấu ngoặc kép\" và\nnhiều dòng", "vi");

        server.verify();
        assertEquals("Nghịch lý năng suất", result.title());
        assertEquals("Backup Gemini Node", result.upstreamName());
        assertEquals(1, result.sources().size());
        assertEquals("https://example.org/psychology", result.sources().get(0).getUrl());
        verify(upstreamRepo, times(2)).save(any());
    }

    @Test
    void generateRawCompletion_omitsJsonEnforcementWhenExpectJsonIsFalse() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.createServer(restTemplate);

        AiModelRepository modelRepo = mock(AiModelRepository.class);
        AiCapabilityRepository capRepo = mock(AiCapabilityRepository.class);
        AiUpstreamEndpointRepository upstreamRepo = mock(AiUpstreamEndpointRepository.class);
        UpstreamHttpUtil httpUtil = new UpstreamHttpUtil(restTemplate);

        ScriptLlmClient client = new ScriptLlmClient(restTemplate, modelRepo, capRepo, upstreamRepo, httpUtil);

        AiDispatchGroup dg = AiDispatchGroup.builder().id(20L).groupCode("dg-html").name("HTML Cluster").build();
        AiModel model = AiModel.builder()
                .id("claude-sonnet")
                .name("Claude Sonnet")
                .provider("anthropic")
                .serviceType("SCRIPT")
                .isActive(true)
                .isMaintenance(false)
                .build();
        AiCapability cap = AiCapability.builder()
                .id(2L)
                .model(model)
                .capabilityCode("script")
                .name("Script")
                .dispatchGroup(dg)
                .isActive(true)
                .build();
        AiUpstreamEndpoint upstream = AiUpstreamEndpoint.builder()
                .id(200L)
                .dispatchGroup(dg)
                .name("OpenAI Compatible Node")
                .priority(1)
                .endpointUrl("https://llm.example.test/v1/chat/completions")
                .httpMethod("POST")
                .headersTemplate("{\"Authorization\": \"Bearer {{API_KEY}}\"}")
                .apiKeyEncrypted("sk-html-1")
                .isActive(true)
                .healthStatus("HEALTHY")
                .consecutiveFailures(0)
                .build();

        when(modelRepo.findById("claude-sonnet")).thenReturn(Optional.of(model));
        when(capRepo.findByModelIdAndIsActiveTrue("claude-sonnet")).thenReturn(List.of(cap));
        when(upstreamRepo.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(20L)).thenReturn(List.of(upstream));
        when(upstreamRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ScriptConfig config = ScriptConfig.builder()
                .modelId("claude-sonnet")
                .temperature(0.7)
                .maxTokens(8192)
                .build();

        server.expect(requestTo("https://llm.example.test/v1/chat/completions"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("response_format"))))
                .andRespond(withSuccess(
                        "{\"choices\":[{\"message\":{\"content\":\"<!DOCTYPE html><html></html>\"}}]}",
                        MediaType.APPLICATION_JSON
                ));

        var raw = client.generateRawCompletion(config, "SYS", "USER", "ctx", "vi", false);
        server.verify();
        assertEquals("<!DOCTYPE html><html></html>", raw.text());
    }
}
