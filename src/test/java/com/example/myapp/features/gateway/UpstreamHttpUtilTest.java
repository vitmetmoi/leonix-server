package com.example.myapp.features.gateway;

import com.example.myapp.features.gateway.dto.UpstreamExecutionResult;
import com.example.myapp.features.upload.PublicMediaUrlResolver;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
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

    @Test
    void dispatchesAndPollsJencaVoiceTtsAsync202Workflow() throws Exception {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer mockServer = MockRestServiceServer.createServer(restTemplate);
        UpstreamHttpUtil util = new UpstreamHttpUtil(restTemplate);

        AiModelRepository modelRepo = mock(AiModelRepository.class);
        AiCapabilityRepository capRepo = mock(AiCapabilityRepository.class);
        AiUpstreamEndpointRepository endpointRepo = mock(AiUpstreamEndpointRepository.class);
        AiModelPricingRepository pricingRepo = mock(AiModelPricingRepository.class);
        AiGatewayServiceImpl gateway = new AiGatewayServiceImpl(modelRepo, capRepo, endpointRepo, pricingRepo, util);

        AiDispatchGroup group = AiDispatchGroup.builder().id(8L).groupCode("dg-jenca-voice").name("Jenca Voice").build();
        AiModel model = AiModel.builder().id("elevenlabs/multilingual-v2").name("ElevenLabs v2").provider("elevenlabs").serviceType("VOICE").build();
        AiCapability cap = AiCapability.builder().id(12L).model(model).capabilityCode("tts").dispatchGroup(group).isActive(true).build();

        AiUpstreamEndpoint endpoint = AiUpstreamEndpoint.builder()
                .id(31L)
                .dispatchGroup(group)
                .name("Jenca Studio Voice API (POST /v1/voice/tts)")
                .priority(1)
                .weight(100)
                .httpMethod("POST")
                .endpointUrl("https://api.jencastudio.com/v1/voice/tts")
                .pollingUrlTemplate("https://api.jencastudio.com/v1/voice/tts/{task_id}")
                .apiKeyEncrypted("jenca_sk_voice_123")
                .headersTemplate("{\"Authorization\":\"Bearer {{API_KEY}}\",\"Content-Type\":\"application/json\"}")
                .requestBodyTemplate("{\"provider\":\"{{PROVIDER}}\",\"modelId\":\"{{MODEL_ID}}\",\"text\":\"{{TEXT}}\",\"voiceId\":\"{{VOICE_ID}}\",\"languageCode\":\"{{LANGUAGE_CODE}}\",\"exportTranscript\":{{EXPORT_SRT}}}")
                .responseMapping("{\"job_id\":\"job.id\",\"status\":\"job.status\",\"output_url\":\"job.audioUrl\",\"progress\":\"job.progress\",\"transcript_srt\":\"job.transcriptSrt\",\"error\":\"job.error\"}")
                .pollResponseMapping("{\"status\":\"job.status\",\"output_url\":\"job.audioUrl\",\"progress\":\"job.progress\",\"transcript_srt\":\"job.transcriptSrt\",\"error\":\"job.error\"}")
                .isActive(true)
                .healthStatus("HEALTHY")
                .consecutiveFailures(0)
                .build();

        when(capRepo.findByModelIdAndCapabilityCodeAndIsActiveTrue("elevenlabs/multilingual-v2", "tts"))
                .thenReturn(Optional.of(cap));
        when(endpointRepo.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(8L))
                .thenReturn(List.of(endpoint));
        when(endpointRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        mockServer.expect(requestTo("https://api.jencastudio.com/v1/voice/tts"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer jenca_sk_voice_123"))
                .andExpect(content().json("""
                        {
                          "provider": "elevenlabs",
                          "modelId": "eleven_multilingual_v2",
                          "text": "Xin chào!",
                          "voiceId": "VOICE_ID",
                          "languageCode": "vi",
                          "exportTranscript": true
                        }
                        """, true))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators
                        .withStatus(org.springframework.http.HttpStatus.ACCEPTED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {
                                  "job": {
                                    "id": 123,
                                    "provider": "elevenlabs",
                                    "modelId": "eleven_multilingual_v2",
                                    "status": "pending",
                                    "progress": 5,
                                    "audioUrl": null,
                                    "expired": false,
                                    "transcriptSrt": null
                                  }
                                }
                                """));

        mockServer.expect(requestTo("https://api.jencastudio.com/v1/voice/tts/123"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer jenca_sk_voice_123"))
                .andRespond(withSuccess("""
                        {
                          "job": {
                            "id": 123,
                            "status": "completed",
                            "progress": 100,
                            "audioUrl": "https://api.jencastudio.com/media/voice/12/123.mp3",
                            "expired": false,
                            "transcriptSrt": "1\\n00:00:00,000 --> 00:00:01,500\\nXin chào!"
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        String resolvedProvider = VoiceModelHelper.resolveVoiceProvider(model, null);
        String resolvedModelId = VoiceModelHelper.resolveUpstreamVoiceModelId(model.getId(), resolvedProvider);
        Map<String, Object> params = Map.of(
                "PROVIDER", resolvedProvider,
                "MODEL_ID", resolvedModelId,
                "TEXT", "Xin chào!",
                "VOICE_ID", "VOICE_ID",
                "LANGUAGE_CODE", "vi",
                "EXPORT_SRT", true
        );

        UpstreamExecutionResult dispatchRes = gateway.dispatchWithFallback("elevenlabs/multilingual-v2", "tts", params);
        assertTrue(dispatchRes.isSuccess());
        assertTrue(dispatchRes.isAsynchronous());
        assertEquals("123", dispatchRes.getWorkerTaskId());

        JsonNode pollRoot = util.executePoll(endpoint, dispatchRes.getWorkerTaskId(), Map.of("task_id", "123"));
        assertEquals("completed", util.resolvePollMapping(endpoint, pollRoot, "status"));
        assertEquals("https://api.jencastudio.com/media/voice/12/123.mp3", util.resolvePollMapping(endpoint, pollRoot, "output_url"));
        assertEquals("100", util.resolvePollMapping(endpoint, pollRoot, "progress"));
        assertTrue(util.resolvePollMapping(endpoint, pollRoot, "transcript_srt").contains("Xin chào!"));
        mockServer.verify();
    }

    @Test
    void handlesAsyncUpstreamDispatchWhenInitialProgressIsMissingOrNull() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer mockServer = MockRestServiceServer.createServer(restTemplate);
        UpstreamHttpUtil util = new UpstreamHttpUtil(restTemplate);

        AiModelRepository modelRepo = mock(AiModelRepository.class);
        AiCapabilityRepository capRepo = mock(AiCapabilityRepository.class);
        AiUpstreamEndpointRepository endpointRepo = mock(AiUpstreamEndpointRepository.class);
        AiModelPricingRepository pricingRepo = mock(AiModelPricingRepository.class);
        AiGatewayServiceImpl gateway = new AiGatewayServiceImpl(modelRepo, capRepo, endpointRepo, pricingRepo, util);

        AiDispatchGroup group = AiDispatchGroup.builder().id(8L).groupCode("dg-grok-video").name("Grok Video").build();
        AiModel model = AiModel.builder().id("xai/grok-imagine-video").name("Grok Video").provider("xai").serviceType("VIDEO").build();
        AiCapability cap = AiCapability.builder().id(18L).model(model).capabilityCode("t2v").dispatchGroup(group).isActive(true).build();
        AiUpstreamEndpoint endpoint = AiUpstreamEndpoint.builder()
                .id(28L)
                .dispatchGroup(group)
                .name("Custom cURL / HTTP Upstream Node")
                .priority(1)
                .weight(100)
                .httpMethod("POST")
                .endpointUrl("https://api.example.com/v1/video")
                .pollingUrlTemplate("https://api.example.com/v1/video/{{task_id}}")
                .headersTemplate("{\"Content-Type\":\"application/json\"}")
                .requestBodyTemplate("{\"prompt\":\"{{PROMPT}}\"}")
                .responseMapping("{\"job_id\":\"taskId\"}")
                .pollResponseMapping("{\"status\":\"status\",\"output_url\":\"videoUrl\"}")
                .isActive(true)
                .healthStatus("HEALTHY")
                .consecutiveFailures(0)
                .build();

        when(modelRepo.findById("xai/grok-imagine-video")).thenReturn(Optional.of(model));
        when(capRepo.findByModelIdAndCapabilityCodeAndIsActiveTrue("xai/grok-imagine-video", "t2v")).thenReturn(Optional.of(cap));
        when(endpointRepo.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(8L)).thenReturn(List.of(endpoint));
        when(endpointRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        mockServer.expect(requestTo("https://api.example.com/v1/video"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"taskId\":\"vid_987654\"}", MediaType.APPLICATION_JSON));

        UpstreamExecutionResult result = gateway.dispatchWithFallback("xai/grok-imagine-video", "t2v", Map.of("PROMPT", "Cafe sunset"));
        assertTrue(result.isSuccess());
        assertTrue(result.isAsynchronous());
        assertEquals("vid_987654", result.getWorkerTaskId());
        assertNull(result.getProgress());
        mockServer.verify();
    }

    @Test
    void stagesNonPublicLocalReferenceImageViaUpstreamMediaUploadAndCachesResult(@TempDir Path tempDir) throws Exception {
        Path localImg = tempDir.resolve("c37bc608-product.jpg");
        Files.write(localImg, new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3});

        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer mockServer = MockRestServiceServer.createServer(restTemplate);
        UpstreamHttpUtil util = new UpstreamHttpUtil(restTemplate);

        AiModelRepository modelRepo = mock(AiModelRepository.class);
        AiCapabilityRepository capRepo = mock(AiCapabilityRepository.class);
        AiUpstreamEndpointRepository endpointRepo = mock(AiUpstreamEndpointRepository.class);
        AiModelPricingRepository pricingRepo = mock(AiModelPricingRepository.class);
        AiGatewayServiceImpl gateway = new AiGatewayServiceImpl(modelRepo, capRepo, endpointRepo, pricingRepo, util);
        gateway.setPublicMediaUrlResolver(new PublicMediaUrlResolver("http://localhost:8080", "/api", tempDir.toString()));

        AiDispatchGroup group = AiDispatchGroup.builder().id(9L).groupCode("dg-seedance").name("Seedance 2.0").build();
        AiModel model = AiModel.builder().id("seedance_2.0").name("Seedance 2.0").provider("jencastudio").serviceType("VIDEO").build();
        AiCapability cap = AiCapability.builder().id(19L).model(model).capabilityCode("i2v").dispatchGroup(group).isActive(true).build();
        AiUpstreamEndpoint endpoint = AiUpstreamEndpoint.builder()
                .id(29L)
                .dispatchGroup(group)
                .name("Jenca Jobs Node")
                .priority(1)
                .weight(100)
                .httpMethod("POST")
                .endpointUrl("https://api.jencastudio.com/v1/jobs")
                .pollingUrlTemplate("https://api.jencastudio.com/v1/jobs/{{task_id}}")
                .apiKeyEncrypted("jenca_sk_test_123")
                .headersTemplate("{\"Authorization\":\"Bearer {{API_KEY}}\",\"Content-Type\":\"application/json\"}")
                .requestBodyTemplate("{\"model\":\"{{MODEL}}\",\"prompt\":\"{{PROMPT}}\",\"mode\":\"{{MODE}}\",\"referenceImages\":\"{{REFERENCE_IMAGES}}\"}")
                .responseMapping("{\"job_id\":\"jobId\",\"status\":\"status\"}")
                .pollResponseMapping("{}")
                .isActive(true)
                .healthStatus("HEALTHY")
                .consecutiveFailures(0)
                .build();

        when(capRepo.findByModelIdAndCapabilityCodeAndIsActiveTrue("seedance_2.0", "i2v")).thenReturn(Optional.of(cap));
        when(endpointRepo.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(9L)).thenReturn(List.of(endpoint));
        when(endpointRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // Expect /v1/media/upload once, then /v1/jobs twice (second dispatch hits cache)
        mockServer.expect(requestTo("https://api.jencastudio.com/v1/media/upload"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer jenca_sk_test_123"))
                .andRespond(withSuccess("{\"url\":\"https://api.jencastudio.com/media/uploads/12/staged.jpg\"}", MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://api.jencastudio.com/v1/jobs"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {
                          "model": "seedance_2.0",
                          "prompt": "Product showcase",
                          "mode": "i2v",
                          "referenceImages": ["https://api.jencastudio.com/media/uploads/12/staged.jpg"]
                        }
                        """, true))
                .andRespond(withSuccess("{\"jobId\":\"job_1\",\"status\":\"QUEUED\"}", MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://api.jencastudio.com/v1/jobs"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {
                          "model": "seedance_2.0",
                          "prompt": "Product showcase",
                          "mode": "i2v",
                          "referenceImages": ["https://api.jencastudio.com/media/uploads/12/staged.jpg"]
                        }
                        """, true))
                .andRespond(withSuccess("{\"jobId\":\"job_2\",\"status\":\"QUEUED\"}", MediaType.APPLICATION_JSON));

        Map<String, Object> params = Map.of(
                "MODEL", "seedance_2.0",
                "PROMPT", "Product showcase",
                "MODE", "i2v",
                "REFERENCE_IMAGES", List.of("/api/uploads/c37bc608-product.jpg"),
                "REFERENCE_IMAGE_URL", "/api/uploads/c37bc608-product.jpg"
        );

        UpstreamExecutionResult res1 = gateway.dispatchWithFallback("seedance_2.0", "i2v", params);
        UpstreamExecutionResult res2 = gateway.dispatchWithFallback("seedance_2.0", "i2v", params);

        assertTrue(res1.isSuccess());
        assertTrue(res1.getRenderedRequestBody().contains("https://api.jencastudio.com/media/uploads/12/staged.jpg"));
        assertTrue(res2.isSuccess());
        mockServer.verify();
    }

    @Test
    void resolvesRelativeReferenceImageToPublicBaseUrlDirectlyWithoutStagingUpload(@TempDir Path tempDir) throws Exception {
        Path localImg = tempDir.resolve("c37bc608-product.jpg");
        Files.write(localImg, new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3});

        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer mockServer = MockRestServiceServer.createServer(restTemplate);
        UpstreamHttpUtil util = new UpstreamHttpUtil(restTemplate);

        AiModelRepository modelRepo = mock(AiModelRepository.class);
        AiCapabilityRepository capRepo = mock(AiCapabilityRepository.class);
        AiUpstreamEndpointRepository endpointRepo = mock(AiUpstreamEndpointRepository.class);
        AiModelPricingRepository pricingRepo = mock(AiModelPricingRepository.class);
        AiGatewayServiceImpl gateway = new AiGatewayServiceImpl(modelRepo, capRepo, endpointRepo, pricingRepo, util);
        gateway.setPublicMediaUrlResolver(new PublicMediaUrlResolver("https://api.leonixstudio.com", "/api", tempDir.toString()));

        AiDispatchGroup group = AiDispatchGroup.builder().id(10L).groupCode("dg-seedance-prod").name("Seedance Prod").build();
        AiModel model = AiModel.builder().id("seedance_2.0").name("Seedance 2.0").provider("jencastudio").serviceType("VIDEO").build();
        AiCapability cap = AiCapability.builder().id(20L).model(model).capabilityCode("i2v").dispatchGroup(group).isActive(true).build();
        AiUpstreamEndpoint endpoint = AiUpstreamEndpoint.builder()
                .id(30L)
                .dispatchGroup(group)
                .name("Jenca Jobs Prod Node")
                .priority(1)
                .weight(100)
                .httpMethod("POST")
                .endpointUrl("https://api.jencastudio.com/v1/jobs")
                .pollingUrlTemplate("https://api.jencastudio.com/v1/jobs/{{task_id}}")
                .apiKeyEncrypted("jenca_sk_test_123")
                .headersTemplate("{\"Authorization\":\"Bearer {{API_KEY}}\",\"Content-Type\":\"application/json\"}")
                .requestBodyTemplate("{\"model\":\"{{MODEL}}\",\"prompt\":\"{{PROMPT}}\",\"mode\":\"{{MODE}}\",\"referenceImages\":\"{{REFERENCE_IMAGES}}\"}")
                .responseMapping("{\"job_id\":\"jobId\",\"status\":\"status\"}")
                .pollResponseMapping("{}")
                .isActive(true)
                .healthStatus("HEALTHY")
                .consecutiveFailures(0)
                .build();

        when(capRepo.findByModelIdAndCapabilityCodeAndIsActiveTrue("seedance_2.0", "i2v")).thenReturn(Optional.of(cap));
        when(endpointRepo.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(10L)).thenReturn(List.of(endpoint));
        when(endpointRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        mockServer.expect(requestTo("https://api.jencastudio.com/v1/jobs"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {
                          "model": "seedance_2.0",
                          "prompt": "Product showcase",
                          "mode": "i2v",
                          "referenceImages": ["https://api.leonixstudio.com/api/uploads/c37bc608-product.jpg"]
                        }
                        """, true))
                .andRespond(withSuccess("{\"jobId\":\"job_prod_1\",\"status\":\"QUEUED\"}", MediaType.APPLICATION_JSON));

        UpstreamExecutionResult res = gateway.dispatchWithFallback("seedance_2.0", "i2v", Map.of(
                "MODEL", "seedance_2.0",
                "PROMPT", "Product showcase",
                "MODE", "i2v",
                "REFERENCE_IMAGES", List.of("/api/uploads/c37bc608-product.jpg")
        ));

        assertTrue(res.isSuccess());
        assertTrue(res.getRenderedRequestBody().contains("https://api.leonixstudio.com/api/uploads/c37bc608-product.jpg"));
        mockServer.verify();
    }

    @Test
    void uploadsPublicReferenceImageWhenExplicitMediaUploadUrlConfiguredOnEndpoint(@TempDir Path tempDir) throws Exception {
        Path localImg = tempDir.resolve("c37bc608-product.jpg");
        Files.write(localImg, new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3});

        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer mockServer = MockRestServiceServer.createServer(restTemplate);
        UpstreamHttpUtil util = new UpstreamHttpUtil(restTemplate);

        AiModelRepository modelRepo = mock(AiModelRepository.class);
        AiCapabilityRepository capRepo = mock(AiCapabilityRepository.class);
        AiUpstreamEndpointRepository endpointRepo = mock(AiUpstreamEndpointRepository.class);
        AiModelPricingRepository pricingRepo = mock(AiModelPricingRepository.class);
        AiGatewayServiceImpl gateway = new AiGatewayServiceImpl(modelRepo, capRepo, endpointRepo, pricingRepo, util);
        gateway.setPublicMediaUrlResolver(new PublicMediaUrlResolver("https://api.leonixstudio.com", "/api", tempDir.toString()));

        AiDispatchGroup group = AiDispatchGroup.builder().id(11L).groupCode("dg-jenca-upload-req").name("Jenca Upload Required").build();
        AiModel model = AiModel.builder().id("seedance_2.0").name("Seedance 2.0").provider("jencastudio").serviceType("VIDEO").build();
        AiCapability cap = AiCapability.builder().id(21L).model(model).capabilityCode("i2v").dispatchGroup(group).isActive(true).build();
        AiUpstreamEndpoint endpoint = AiUpstreamEndpoint.builder()
                .id(31L)
                .dispatchGroup(group)
                .name("Jenca Explicit Upload Node")
                .priority(1)
                .weight(100)
                .httpMethod("POST")
                .endpointUrl("https://api.jencastudio.com/v1/jobs")
                .pollingUrlTemplate("https://api.jencastudio.com/v1/jobs/{task_id}")
                .mediaUploadUrl("https://api.jencastudio.com/v1/media/upload")
                .apiKeyEncrypted("jenca_sk_test_123")
                .headersTemplate("{\"Authorization\":\"Bearer {{API_KEY}}\",\"Content-Type\":\"application/json\"}")
                .requestBodyTemplate("{\"model\":\"{{MODEL}}\",\"prompt\":\"{{PROMPT}}\",\"mode\":\"{{MODE}}\",\"referenceImages\":\"{{REFERENCE_IMAGES}}\"}")
                .responseMapping("{\"job_id\":\"jobId\",\"status\":\"status\"}")
                .pollResponseMapping("{}")
                .isActive(true)
                .healthStatus("HEALTHY")
                .consecutiveFailures(0)
                .build();

        when(capRepo.findByModelIdAndCapabilityCodeAndIsActiveTrue("seedance_2.0", "i2v")).thenReturn(Optional.of(cap));
        when(endpointRepo.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(11L)).thenReturn(List.of(endpoint));
        when(endpointRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // Even though app.public-base-url resolved /api/uploads/... -> https://api.leonixstudio.com/api/uploads/...,
        // explicit mediaUploadUrl MUST force uploading via /v1/media/upload first.
        mockServer.expect(requestTo("https://api.jencastudio.com/v1/media/upload"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer jenca_sk_test_123"))
                .andRespond(withSuccess("{\"key\":\"uploads/12/6b1e.png\",\"url\":\"https://api.jencastudio.com/media/uploads/12/6b1e.png\"}", MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://api.jencastudio.com/v1/jobs"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {
                          "model": "seedance_2.0",
                          "prompt": "The bottle turns left",
                          "mode": "i2v",
                          "referenceImages": ["https://api.jencastudio.com/media/uploads/12/6b1e.png"]
                        }
                        """, true))
                .andRespond(withSuccess("{\"jobId\":\"job_upload_1\",\"status\":\"QUEUED\"}", MediaType.APPLICATION_JSON));

        UpstreamExecutionResult res = gateway.dispatchWithFallback("seedance_2.0", "i2v", Map.of(
                "MODEL", "seedance_2.0",
                "PROMPT", "The bottle turns left",
                "MODE", "i2v",
                "REFERENCE_IMAGES", List.of("/api/uploads/c37bc608-product.jpg")
        ));

        assertTrue(res.isSuccess());
        assertTrue(res.getRenderedRequestBody().contains("https://api.jencastudio.com/media/uploads/12/6b1e.png"));
        mockServer.verify();
    }

    @Test
    void reuploadsExternalHttpsReferenceAndSkipsAlreadyHostedUrlsWhenMediaUploadUrlSet(@TempDir Path tempDir) throws Exception {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer mockServer = MockRestServiceServer.createServer(restTemplate);
        UpstreamHttpUtil util = new UpstreamHttpUtil(restTemplate);

        AiModelRepository modelRepo = mock(AiModelRepository.class);
        AiCapabilityRepository capRepo = mock(AiCapabilityRepository.class);
        AiUpstreamEndpointRepository endpointRepo = mock(AiUpstreamEndpointRepository.class);
        AiModelPricingRepository pricingRepo = mock(AiModelPricingRepository.class);
        AiGatewayServiceImpl gateway = new AiGatewayServiceImpl(modelRepo, capRepo, endpointRepo, pricingRepo, util);
        gateway.setPublicMediaUrlResolver(new PublicMediaUrlResolver("https://api.leonixstudio.com", "/api", tempDir.toString()));

        AiDispatchGroup group = AiDispatchGroup.builder().id(12L).groupCode("dg-jenca-reup").name("Jenca Reupload").build();
        AiModel model = AiModel.builder().id("seedance_2.0").name("Seedance 2.0").provider("jencastudio").serviceType("VIDEO").build();
        AiCapability cap = AiCapability.builder().id(22L).model(model).capabilityCode("i2v").dispatchGroup(group).isActive(true).build();
        AiUpstreamEndpoint endpoint = AiUpstreamEndpoint.builder()
                .id(32L)
                .dispatchGroup(group)
                .name("Jenca Node")
                .priority(1)
                .weight(100)
                .httpMethod("POST")
                .endpointUrl("https://api.jencastudio.com/v1/jobs")
                .mediaUploadUrl("https://api.jencastudio.com/v1/media/upload")
                .apiKeyEncrypted("jenca_sk_test_123")
                .headersTemplate("{\"Authorization\":\"Bearer {{API_KEY}}\",\"Content-Type\":\"application/json\"}")
                .requestBodyTemplate("{\"model\":\"{{MODEL}}\",\"referenceImages\":\"{{REFERENCE_IMAGES}}\"}")
                .responseMapping("{\"job_id\":\"jobId\"}")
                .pollResponseMapping("{}")
                .isActive(true)
                .healthStatus("HEALTHY")
                .consecutiveFailures(0)
                .build();

        when(capRepo.findByModelIdAndCapabilityCodeAndIsActiveTrue("seedance_2.0", "i2v")).thenReturn(Optional.of(cap));
        when(endpointRepo.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(12L)).thenReturn(List.of(endpoint));
        when(endpointRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // 1. Third-party CDN image gets fetched and uploaded once to /v1/media/upload;
        // 2. Existing api.jencastudio.com URL is preserved directly without re-uploading.
        mockServer.expect(requestTo("https://cdn.example.com/bag.png"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 1, 2}, MediaType.IMAGE_PNG));

        mockServer.expect(requestTo("https://api.jencastudio.com/v1/media/upload"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer jenca_sk_test_123"))
                .andRespond(withSuccess("{\"url\":\"https://api.jencastudio.com/media/uploads/12/from-cdn.png\"}", MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://api.jencastudio.com/v1/jobs"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {
                          "model": "seedance_2.0",
                          "referenceImages": [
                            "https://api.jencastudio.com/media/uploads/12/from-cdn.png",
                            "https://api.jencastudio.com/media/uploads/12/already-hosted.png"
                          ]
                        }
                        """, true))
                .andRespond(withSuccess("{\"jobId\":\"job_reup_1\"}", MediaType.APPLICATION_JSON));

        UpstreamExecutionResult res = gateway.dispatchWithFallback("seedance_2.0", "i2v", Map.of(
                "MODEL", "seedance_2.0",
                "REFERENCE_IMAGES", List.of(
                        "https://cdn.example.com/bag.png",
                        "https://api.jencastudio.com/media/uploads/12/already-hosted.png"
                )
        ));

        assertTrue(res.isSuccess());
        mockServer.verify();
    }

    @Test
    void injectsUploadedReferenceImagesAndModeIntoCustomTemplateWhenMediaUploadUrlConfigured(@TempDir Path tempDir) throws Exception {
        Path localImg = tempDir.resolve("bag.jpg");
        Files.write(localImg, new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 9, 8, 7});

        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer mockServer = MockRestServiceServer.createServer(restTemplate);
        UpstreamHttpUtil util = new UpstreamHttpUtil(restTemplate);

        AiModelRepository modelRepo = mock(AiModelRepository.class);
        AiCapabilityRepository capRepo = mock(AiCapabilityRepository.class);
        AiUpstreamEndpointRepository endpointRepo = mock(AiUpstreamEndpointRepository.class);
        AiModelPricingRepository pricingRepo = mock(AiModelPricingRepository.class);
        AiGatewayServiceImpl gateway = new AiGatewayServiceImpl(modelRepo, capRepo, endpointRepo, pricingRepo, util);
        gateway.setPublicMediaUrlResolver(new PublicMediaUrlResolver("https://api.leonixstudio.com", "/api", tempDir.toString()));

        AiDispatchGroup group = AiDispatchGroup.builder().id(13L).groupCode("dg-grok-video").name("Grok Video").build();
        AiModel model = AiModel.builder().id("xai/grok-imagine-video").name("Grok Video").provider("xai").serviceType("VIDEO").build();
        AiCapability cap = AiCapability.builder().id(23L).model(model).capabilityCode("i2v").dispatchGroup(group).isActive(true).build();
        // Deliberately omit {{REFERENCE_IMAGES}} and {{MODE}} in template (exact user custom template case)
        AiUpstreamEndpoint endpoint = AiUpstreamEndpoint.builder()
                .id(33L)
                .dispatchGroup(group)
                .name("Custom cURL / HTTP Upstream Node")
                .priority(1)
                .weight(100)
                .httpMethod("POST")
                .endpointUrl("https://api.jencastudio.com/v1/jobs")
                .pollingUrlTemplate("https://api.jencastudio.com/v1/jobs/{task_id}")
                .mediaUploadUrl("https://api.jencastudio.com/v1/media/upload")
                .apiKeyEncrypted("jenca_sk_test_123")
                .headersTemplate("{\"Authorization\":\"Bearer {{API_KEY}}\",\"Content-Type\":\"application/json\"}")
                .requestBodyTemplate("{\"prompt\":\"{{PROMPT}}\",\"model\":\"{{model}}\",\"duration\":\"{{DURATION}}\",\"aspect_ratio\":\"{{ASPECT_RATIO}}\"}")
                .responseMapping("{\"job_id\":\"jobId\"}")
                .pollResponseMapping("{}")
                .isActive(true)
                .healthStatus("HEALTHY")
                .consecutiveFailures(0)
                .build();

        when(capRepo.findByModelIdAndCapabilityCodeAndIsActiveTrue("xai/grok-imagine-video", "i2v")).thenReturn(Optional.of(cap));
        when(endpointRepo.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(13L)).thenReturn(List.of(endpoint));
        when(endpointRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        mockServer.expect(requestTo("https://api.jencastudio.com/v1/media/upload"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer jenca_sk_test_123"))
                .andRespond(withSuccess("{\"url\":\"https://api.jencastudio.com/media/uploads/12/bag.jpg\"}", MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://api.jencastudio.com/v1/jobs"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {
                          "prompt": "đổi màu túi sách này",
                          "model": "xai/grok-imagine-video",
                          "duration": "5s",
                          "aspect_ratio": "16:9",
                          "mode": "i2v",
                          "referenceImages": ["https://api.jencastudio.com/media/uploads/12/bag.jpg"]
                        }
                        """, true))
                .andRespond(withSuccess("{\"jobId\":\"5823\"}", MediaType.APPLICATION_JSON));

        UpstreamExecutionResult res = gateway.dispatchWithFallback("xai/grok-imagine-video", "i2v", Map.of(
                "MODEL", "xai/grok-imagine-video",
                "model", "xai/grok-imagine-video",
                "PROMPT", "đổi màu túi sách này",
                "MODE", "i2v",
                "mode", "i2v",
                "DURATION", "5s",
                "ASPECT_RATIO", "16:9",
                "REFERENCE_IMAGES", List.of("/api/uploads/bag.jpg")
        ));

        assertTrue(res.isSuccess());
        assertTrue(res.getRenderedRequestBody().contains("https://api.jencastudio.com/media/uploads/12/bag.jpg"));
        assertTrue(res.getRenderedRequestBody().contains("\"mode\":\"i2v\""));
        mockServer.verify();
    }
}
