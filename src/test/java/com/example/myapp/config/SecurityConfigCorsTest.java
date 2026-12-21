package com.example.myapp.config;

import com.example.myapp.config.jwt.JwtAuthenticationFilter;
import com.example.myapp.features.auth.CustomUserDetailsService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;

class SecurityConfigCorsTest {

    @Test
    void usesConfiguredOriginsAndTrimsCommaSeparatedValues() {
        SecurityConfig securityConfig = new SecurityConfig(
                mock(JwtAuthenticationFilter.class),
                mock(CustomUserDetailsService.class));
        ReflectionTestUtils.setField(
                securityConfig,
                "allowedOrigins",
                " https://www.leonixstudio.com, https://admin.leonixstudio.com ");

        CorsConfigurationSource source = securityConfig.corsConfigurationSource();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/jobs");
        CorsConfiguration configuration = source.getCorsConfiguration(request);

        assertEquals("https://www.leonixstudio.com", configuration.checkOrigin("https://www.leonixstudio.com"));
        assertEquals("https://admin.leonixstudio.com", configuration.checkOrigin("https://admin.leonixstudio.com"));
        assertNull(configuration.checkOrigin("https://untrusted.example"));
    }
}
