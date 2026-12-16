package com.example.myapp.features.upload;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PublicMediaUrlResolverTest {

    @AfterEach
    void cleanupRequestContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void resolvesRelativeUploadAndMediaUrlsUsingConfiguredPublicBaseUrl(@TempDir Path tempDir) {
        PublicMediaUrlResolver resolver = new PublicMediaUrlResolver(
                "https://api.leonixstudio.com",
                "/api",
                tempDir.toString()
        );

        assertEquals(
                "https://api.leonixstudio.com/api/uploads/c37bc608-1214-45a3-b32a-d2e7cc482b93.jpg",
                resolver.toPublicUrl("/api/uploads/c37bc608-1214-45a3-b32a-d2e7cc482b93.jpg")
        );
        assertEquals(
                "https://api.leonixstudio.com/api/uploads/media/still_1.png",
                resolver.toPublicUrl("/uploads/media/still_1.png")
        );
        assertEquals(
                "https://api.jencastudio.com/media/uploads/12/6b1e.png",
                resolver.toPublicUrl("https://api.jencastudio.com/media/uploads/12/6b1e.png")
        );
        // Never prepend base origin onto browser blob: or data: URIs
        assertEquals(
                "blob:https://leonixstudio.com/e64ff435-495e-451d-9d0b-13d4e17dd116",
                resolver.toPublicUrl("blob:https://leonixstudio.com/e64ff435-495e-451d-9d0b-13d4e17dd116")
        );
        // Upgrades localhost URL when explicit public domain is configured
        assertEquals(
                "https://api.leonixstudio.com/api/uploads/c37bc.jpg",
                resolver.toPublicUrl("http://localhost:8080/api/uploads/c37bc.jpg")
        );
    }

    @Test
    void avoidsDoubleContextPathWhenPublicBaseUrlIncludesApi(@TempDir Path tempDir) {
        PublicMediaUrlResolver resolver = new PublicMediaUrlResolver(
                "https://api.leonixstudio.com/api/",
                "/api",
                tempDir.toString()
        );

        List<String> resolved = resolver.toPublicUrls(List.of(
                "/api/uploads/a.png",
                "/uploads/media/b.png"
        ));
        assertEquals(List.of(
                "https://api.leonixstudio.com/api/uploads/a.png",
                "https://api.leonixstudio.com/api/uploads/media/b.png"
        ), resolved);
    }

    @Test
    void fallsBackToForwardedHttpServletRequestWhenConfigBlank(@TempDir Path tempDir) {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setScheme("https");
        req.setServerName("api.leonixstudio.com");
        req.setServerPort(443);
        req.setContextPath("/api");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));

        PublicMediaUrlResolver resolver = new PublicMediaUrlResolver("", "/api", tempDir.toString());

        assertEquals(
                "https://api.leonixstudio.com/api/uploads/bag.jpg",
                resolver.toPublicUrl("/api/uploads/bag.jpg")
        );
        assertEquals(
                "https://api.leonixstudio.com/api/uploads/media/clip.mp4",
                resolver.toPublicUrl("/uploads/media/clip.mp4")
        );
    }

    @Test
    void resolvesLocalUploadPathAndRejectsTraversal(@TempDir Path tempDir) throws Exception {
        Path img = tempDir.resolve("c37bc.png");
        Files.write(img, new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A});

        PublicMediaUrlResolver resolver = new PublicMediaUrlResolver("", "/api", tempDir.toString());

        assertEquals(img.toAbsolutePath().normalize(), resolver.resolveLocalUploadPath("/api/uploads/c37bc.png"));
        assertEquals(img.toAbsolutePath().normalize(), resolver.resolveLocalUploadPath("http://localhost:8080/api/uploads/c37bc.png?v=1"));
        assertNull(resolver.resolveLocalUploadPath("/api/uploads/../../etc/passwd"));
        assertTrue(resolver.isStageableImageFile(img));
        assertFalse(resolver.isPublicHttpUrl("http://localhost:8080/api/uploads/c37bc.png"));
        assertTrue(resolver.isPublicHttpUrl("https://api.leonixstudio.com/api/uploads/c37bc.png"));
    }
}
