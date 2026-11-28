package com.example.myapp.features.gateway;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UpstreamHttpUtilTest {
    @Test
    void resolvesFirstOutputFromNestedPollingResponse() throws Exception {
        UpstreamHttpUtil util = new UpstreamHttpUtil(new RestTemplate());
        AiUpstreamEndpoint endpoint = new AiUpstreamEndpoint();
        endpoint.setPollResponseMapping("{\"output_url\":\"job.outputs[0]\"}");

        var root = new ObjectMapper().readTree("{\"job\":{\"outputs\":[\"/media/jobs/1957/video.mp4\"]}}");

        assertEquals("/media/jobs/1957/video.mp4", util.resolvePollMapping(endpoint, root, "output_url"));
    }
}
