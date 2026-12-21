package com.example.myapp.features.upload;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(MockitoExtension.class)
class FileUploadServiceTest {

    @InjectMocks
    private FileUploadService service;

    @Test
    void rejectsSvgAndUsesSafeExtensionFromContentType(@org.junit.jupiter.api.io.TempDir Path tempDir) throws Exception {
        ReflectionTestUtils.setField(service, "uploadDir", tempDir.toString());

        MockMultipartFile svg = new MockMultipartFile(
                "file", "payload.html", "image/svg+xml", "<svg/>".getBytes());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> service.uploadImage(svg));

        MockMultipartFile png = new MockMultipartFile(
                "file", "payload.html", "image/png", new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47});
        var response = service.uploadImage(png);

        assertTrue(response.getFileName().endsWith(".png"));
        assertFalse(response.getFileName().endsWith(".html"));
        assertTrue(Files.exists(tempDir.resolve(response.getFileName())));
    }
}
