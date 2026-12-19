package com.example.myapp.features.voice;

import com.example.myapp.features.gateway.AiProvider;
import com.example.myapp.features.gateway.AiProviderRepository;
import com.example.myapp.features.voice.dto.AdminSyncVoicesRequest;
import com.example.myapp.features.voice.dto.AdminSyncVoicesResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AdminVoiceServiceTest {

    private static final String ONE_VOICE = """
            { "voices": [ { "voice_id": "v_1", "name": "Voice One" } ] }
            """;

    private AiProviderRepository providerRepo;
    private AiVoiceRepository voiceRepo;
    private MockRestServiceServer mockServer;
    private AdminVoiceService service;

    @BeforeEach
    void setUp() {
        providerRepo = mock(AiProviderRepository.class);
        voiceRepo = mock(AiVoiceRepository.class);
        RestTemplate restTemplate = new RestTemplate();
        mockServer = MockRestServiceServer.createServer(restTemplate);
        service = new AdminVoiceService(providerRepo, voiceRepo, restTemplate, new ObjectMapper(), new com.example.myapp.config.OutboundUrlValidator());

        when(providerRepo.findById("elevenlabs")).thenReturn(Optional.of(
                AiProvider.builder().id("elevenlabs").name("ElevenLabs").build()));
        when(providerRepo.save(any(AiProvider.class))).thenAnswer(inv -> inv.getArgument(0));
        when(voiceRepo.findByAiProviderIdOrderBySortOrderAscIdAsc("elevenlabs")).thenReturn(java.util.List.of());
        when(voiceRepo.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void syncAppendsProviderPageAndPageSizeToBareUrl() {
        expectGet("https://api.jencastudio.com/v1/voice/voices?provider=elevenlabs&all=1&page=2&page_size=50&search=mai");

        AdminSyncVoicesResponse res = service.syncVoicesFromEndpoint("elevenlabs", AdminSyncVoicesRequest.builder()
                .endpointUrl("https://api.jencastudio.com/v1/voice/voices")
                .httpMethod("GET")
                .all(true)
                .page(2)
                .pageSize(50)
                .search("mai")
                .build());

        mockServer.verify();
        assertEquals(1, res.getFetchedCount());
    }

    @Test
    void syncOmitsParamsThatWereNotProvided() {
        expectGet("https://api.jencastudio.com/v1/voice/voices?provider=elevenlabs");

        service.syncVoicesFromEndpoint("elevenlabs", AdminSyncVoicesRequest.builder()
                .endpointUrl("https://api.jencastudio.com/v1/voice/voices")
                .httpMethod("GET")
                .build());

        mockServer.verify();
    }

    @Test
    void syncKeepsProviderAndQueryAlreadyInTheUrl() {
        expectGet("https://api.jencastudio.com/v1/voice/voices?provider=minimax&page_size=100&all=0&page=1");

        service.syncVoicesFromEndpoint("elevenlabs", AdminSyncVoicesRequest.builder()
                .endpointUrl("https://api.jencastudio.com/v1/voice/voices?provider=minimax&page_size=100")
                .httpMethod("GET")
                .all(false)
                .page(1)
                .build());

        mockServer.verify();
    }

    @Test
    void syncSendsAllAsZeroWhenRequested() {
        expectGet("https://api.jencastudio.com/v1/voice/voices?provider=elevenlabs&all=0");

        service.syncVoicesFromEndpoint("elevenlabs", AdminSyncVoicesRequest.builder()
                .endpointUrl("https://api.jencastudio.com/v1/voice/voices")
                .httpMethod("GET")
                .all(false)
                .build());

        mockServer.verify();
    }

    @Test
    void syncJoinsCleanlyWhenUrlQueryHasNoProvider() {
        expectGet("https://api.jencastudio.com/v1/voice/voices?lang=vi&provider=elevenlabs&all=1");

        service.syncVoicesFromEndpoint("elevenlabs", AdminSyncVoicesRequest.builder()
                .endpointUrl("https://api.jencastudio.com/v1/voice/voices?lang=vi")
                .httpMethod("GET")
                .all(true)
                .build());

        mockServer.verify();
    }

    @Test
    void syncTreatsProviderWithDifferentCaseAsAbsent() {
        expectGet("https://api.jencastudio.com/v1/voice/voices?Provider=minimax&provider=elevenlabs");

        service.syncVoicesFromEndpoint("elevenlabs", AdminSyncVoicesRequest.builder()
                .endpointUrl("https://api.jencastudio.com/v1/voice/voices?Provider=minimax")
                .httpMethod("GET")
                .build());

        mockServer.verify();
    }

    @Test
    void syncDoesNotAddParamsToPostRequests() {
        mockServer.expect(requestTo("https://api.jencastudio.com/v1/voice/voices"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.method(HttpMethod.POST))
                .andRespond(withSuccess(ONE_VOICE, MediaType.APPLICATION_JSON));

        service.syncVoicesFromEndpoint("elevenlabs", AdminSyncVoicesRequest.builder()
                .endpointUrl("https://api.jencastudio.com/v1/voice/voices")
                .httpMethod("POST")
                .page(3)
                .pageSize(25)
                .build());

        mockServer.verify();
    }

    private void expectGet(String url) {
        mockServer.expect(requestTo(url))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.method(HttpMethod.GET))
                .andRespond(withSuccess(ONE_VOICE, MediaType.APPLICATION_JSON));
    }
}
