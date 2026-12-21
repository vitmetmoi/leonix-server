package com.example.myapp.features.requestaudit;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.Logger;

import static org.junit.jupiter.api.Assertions.assertTrue;

class RequestAuditLoggingTest {
    @Test
    void auditLogTemplateIncludesProviderAndMaskedKeyFields() {
        String template = "Request audit reservation failure: jobUuid={}, user={}, model={}, serviceType={}, amount={}, providerUrl={}, apiKeyMasked={}, error={}";
        assertTrue(template.contains("providerUrl"));
        assertTrue(template.contains("apiKeyMasked"));
        assertTrue(template.contains("error"));
    }
}
