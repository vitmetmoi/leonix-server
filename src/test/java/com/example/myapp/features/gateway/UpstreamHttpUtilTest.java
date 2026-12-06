package com.example.myapp.features.gateway;

import com.example.myapp.features.gateway.dto.UpstreamExecutionResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class UpstreamHttpUtilTest {

    @Test
    void resolvesFirstOutputFromNestedPollingResponse() throws Exception {
        UpstreamHttpUtil util = new UpstreamHttpUtil(new RestTemplate());
        AiUpstreamEndpoint endpoint = new AiUpstreamEndpoint();
        endpoint.setPollResponseMapping("{\"output_url\":\"job.outputs[0]\"}");

        var root = new ObjectMapper().readTree("{\"job\":{\"outputs\":[\"/media/jobs/1957/video.mp4\"]}}");

        assertEquals("/media/jobs/1957/video.mp4", util.resolvePollMapping(endpoint, root, "output_url"));
    }

    @Test
    void executesSynchronousJencaImagesDispatchWithArrayReferenceImagesAndNoStatusField() throws Exception {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer mockServer = MockRestServiceServer.createServer(restTemplate);
        UpstreamHttpUtil util = new UpstreamHttpUtil(restTemplate);

        AiModelRepository modelRepo = mock(AiModelRepository.class);
        AiCapabilityRepository capRepo = mock(AiCapabilityRepository.class);
        AiUpstreamEndpointRepository endpointRepo = mock(AiUpstreamEndpointRepository.class);
        AiModelPricingRepository pricingRepo = mock(AiModelPricingRepository.class);

        AiGatewayServiceImpl gateway = new AiGatewayServiceImpl(
                modelRepo, capRepo, endpointRepo, pricingRepo, util
        );

        AiDispatchGroup group = AiDispatchGroup.builder()
                .id(7L)
                .groupCode("dg-jenca-image")
                .name("Jenca Image")
                .build();

        AiModel model = AiModel.builder()
                .id("google/nano-banana-2")
                .name("Nano Banana 2")
                .provider("google")
                .serviceType("IMAGE")
                .build();

        AiCapability cap = AiCapability.builder()
                .id(11L)
                .model(model)
                .capabilityCode("i2i")
                .dispatchGroup(group)
                .isActive(true)
                .build();

        AiUpstreamEndpoint endpoint = AiUpstreamEndpoint.builder()
                .id(21L)
                .dispatchGroup(group)
                .name("Jenca Images Node")
                .priority(1)
                .weight(100)
                .httpMethod("POST")
                .endpointUrl("https://api.jencastudio.com/v1/images")
                .pollingUrlTemplate("")
                .apiKeyEncrypted("jenca_sk_test_123")
                .headersTemplate("{\"Authorization\": \"Bearer {{API_KEY}}\", \"Content-Type\": \"application/json\"}")
                .requestBodyTemplate("{\"model\":\"{{MODEL}}\",\"prompt\":\"{{PROMPT}}\",\"mode\":\"{{MODE}}\",\"aspectRatio\":\"{{ASPECT_RATIO}}\",\"resolution\":\"{{RESOLUTION}}\",\"referenceImages\":\"{{REFERENCE_IMAGES}}\"}")
                .responseMapping("{\"output_url\":\"images[0]\"}")
                .pollResponseMapping("{}")
                .isActive(true)
                .healthStatus("HEALTHY")
                .consecutiveFailures(0)
                .build();

        when(capRepo.findByModelIdAndCapabilityCodeAndIsActiveTrue("google/nano-banana-2", "i2i"))
                .thenReturn(Optional.of(cap));
        when(endpointRepo.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(7L))
                .thenReturn(List.of(endpoint));
        when(endpointRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        mockServer.expect(requestTo("https://api.jencastudio.com/v1/images"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer jenca_sk_test_123"))
                .andExpect(content().json("""
                        {
                          "model": "google/nano-banana-2",
                          "prompt": "Same bottle on a dark wood table, keep \\"the\\" label",
                          "mode": "i2i",
                          "aspectRatio": "1:1",
                          "resolution": "1k",
                          "referenceImages": ["https://api.jencastudio.com/media/uploads/12/6b1e.png"]
                        }
                        """, true))
                .andRespond(withSuccess("""
                        {
                          "images": [
                            "https://api.jencastudio.com/media/images/12/9f3c.png"
                          ],
                          "cost": 95
                        }
                        """, MediaType.APPLICATION_JSON));

        Map<String, Object> params = Map.of(
                "MODEL", "google/nano-banana-2",
                "PROMPT", "Same bottle on a dark wood table, keep \"the\" label",
                "MODE", "i2i",
                "ASPECT_RATIO", "1:1",
                "RESOLUTION", "1k",
                "REFERENCE_IMAGES", List.of("https://api.jencastudio.com/media/uploads/12/6b1e.png")
        );

        UpstreamExecutionResult result = gateway.dispatchWithFallback("google/nano-banana-2", "i2i", params);

        mockServer.verify();
        assertTrue(result.isSuccess());
        assertFalse(result.isAsynchronous());
        assertEquals(100, result.getProgress());
        assertEquals("https://api.jencastudio.com/media/images/12/9f3c.png", result.getOutputUrl());
    }

    @Test
    void retriesOnceOnTransientUnexpectedEofDuringDispatch() throws Exception {
        RestTemplate restTemplate = mock(RestTemplate.class);
        UpstreamHttpUtil util = new UpstreamHttpUtil(restTemplate);

        AiUpstreamEndpoint endpoint = AiUpstreamEndpoint.builder()
                .id(9L)
                .name("Jenca Video Node")
                .httpMethod("POST")
                .endpointUrl("https://api.jencastudio.com/v1/jobs")
                .headersTemplate("{\"Authorization\":\"Bearer {{API_KEY}}\",\"Content-Type\":\"application/json\"}")
                .requestBodyTemplate("{\"model\":\"{{MODEL}}\",\"prompt\":\"{{PROMPT}}\"}")
                .responseMapping("{\"job_id\":\"jobId\"}")
                .apiKeyEncrypted("sk-test")
                .build();

        when(restTemplate.exchange(
                eq("https://api.jencastudio.com/v1/jobs"),
                eq(HttpMethod.POST),
                any(),
                eq(String.class)
        ))
                .thenThrow(new org.springframework.web.client.ResourceAccessException(
                        "I/O error on POST request",
                        new java.net.SocketException("Unexpected end of file from server")
                ))
                .thenReturn(org.springframework.http.ResponseEntity.status(201).body("{\"jobId\":2026,\"cost\":630}"));

        Map<String, Object> params = Map.of("MODEL", "xai/grok-imagine-video", "PROMPT", "Hello \"world\"");
        JsonNode root = util.executeCall(endpoint, params);

        assertEquals("2026", util.resolveMapping(endpoint, root, "job_id"));
        assertTrue(util.renderRequestBody(endpoint, params).contains("\\\"world\\\""));
    }
}
