package com.example.myapp.features.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AiGatewayPricingTest {

    @Test
    void calculatePrice_fallsBackFromI2iToT2iTierAtSameResolutionAndDuration() {
        AiModel model = AiModel.builder().id("openai-compatible-image").build();
        AiModelPricing tier = AiModelPricing.builder()
                .model(model)
                .capabilityCode("t2i")
                .resolution("1k")
                .duration(null)
                .sellPrice(new BigDecimal("150.00"))
                .build();

        AiModelPricingRepository pricingRepository = mock(AiModelPricingRepository.class);
        when(pricingRepository.findByModelId("openai-compatible-image")).thenReturn(List.of(tier));

        AiGatewayServiceImpl gateway = new AiGatewayServiceImpl(
                mock(AiModelRepository.class),
                mock(AiCapabilityRepository.class),
                mock(AiUpstreamEndpointRepository.class),
                pricingRepository,
                new UpstreamHttpUtil(new RestTemplate())
        );

        assertEquals(new BigDecimal("150.00"), gateway.calculatePrice(
                "openai-compatible-image", "i2i", "1k", null, null));
    }
}
