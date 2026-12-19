package com.example.myapp.features.upload;

import com.example.myapp.features.upload.dto.UploadResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.*;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Service
@Slf4j
public class FileUploadService {

    @Value("${app.upload.dir:uploads}")
    private String uploadDir;

    private static final List<String> ALLOWED_IMAGE_TYPES = Arrays.asList(
            "image/jpeg",
            "image/png",
            "image/webp",
            "image/gif"
    );

    private static final List<String> ALLOWED_VIDEO_TYPES = Arrays.asList(
            "video/mp4",
            "video/webm",
            "video/quicktime"
    );

    private static final List<String> ALLOWED_AUDIO_TYPES = Arrays.asList(
            "audio/mpeg",
            "audio/mp3",
            "audio/wav",
            "audio/x-wav",
            "audio/wave",
            "audio/ogg",
            "audio/aac",
            "audio/mp4",
            "audio/x-m4a",
            "audio/webm"
    );

    private static final long MAX_VIDEO_BYTES = 100L * 1024L * 1024L;
    private static final long MAX_AUDIO_BYTES = 40L * 1024L * 1024L;

    public UploadResponse uploadImage(MultipartFile file) {
        return storeValidatedFile(file, ALLOWED_IMAGE_TYPES, 15L * 1024L * 1024L, "", "image.png",
                "Only image files (JPEG, PNG, WEBP, GIF, SVG) are allowed");
    }

    public UploadResponse uploadMedia(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Cannot upload an empty file");
        }
        String ct = file.getContentType() != null ? file.getContentType().toLowerCase() : "";
        if (ALLOWED_VIDEO_TYPES.contains(ct)) {
            return storeValidatedFile(file, ALLOWED_VIDEO_TYPES, MAX_VIDEO_BYTES, "media", "video.mp4",
                    "Only MP4, WebM, and MOV videos are allowed");
        }
        if (ALLOWED_AUDIO_TYPES.contains(ct)) {
            return storeValidatedFile(file, null, MAX_AUDIO_BYTES, "media", "audio.mp3",
                    "Only audio files up to 40MB are allowed");
        }
        if (ALLOWED_IMAGE_TYPES.contains(ct)) {
            return storeValidatedFile(file, ALLOWED_IMAGE_TYPES, 15L * 1024L * 1024L, "media", "image.png",
                    "Only image files (JPEG, PNG, WEBP, GIF, SVG) are allowed");
        }
        throw new IllegalArgumentException("Unsupported media content type: " + ct);
    }

    private UploadResponse storeValidatedFile(
            MultipartFile file,
            List<String> allowedTypes,
            long maxBytes,
            String subDir,
            String defaultName,
            String typeErrorMessage
    ) {
        log.info("Processing file upload: originalFilename={}, size={} bytes, contentType={}",
                file != null ? file.getOriginalFilename() : null,
                file != null ? file.getSize() : 0,
                file != null ? file.getContentType() : null);

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Cannot upload an empty file");
        }
        if (file.getSize() > maxBytes) {
            throw new IllegalArgumentException("File exceeds maximum allowed size (" + (maxBytes / (1024 * 1024)) + " MB)");
        }

        String contentType = file.getContentType();
        if (allowedTypes != null && (contentType == null || !allowedTypes.contains(contentType.toLowerCase()))) {
            log.warn("Upload rejected: unsupported content type '{}'", contentType);
            throw new IllegalArgumentException(typeErrorMessage);
        }

        try {
            Path targetFolder = (subDir == null || subDir.isBlank())
                    ? Paths.get(uploadDir).toAbsolutePath().normalize()
                    : Paths.get(uploadDir, subDir).toAbsolutePath().normalize();
            if (!Files.exists(targetFolder)) {
                Files.createDirectories(targetFolder);
            }

            String extension = extensionFor(contentType, defaultName);
            String generatedFileName = UUID.randomUUID().toString() + extension;
            Path targetLocation = targetFolder.resolve(generatedFileName);

            Files.copy(file.getInputStream(), targetLocation, StandardCopyOption.REPLACE_EXISTING);
            log.info("Media file saved to: {}", targetLocation);

            String fileUrl = (subDir == null || subDir.isBlank())
                    ? "/api/uploads/" + generatedFileName
                    : "/api/uploads/" + subDir + "/" + generatedFileName;

            return UploadResponse.builder()
                    .fileName(generatedFileName)
                    .fileUrl(fileUrl)
                    .contentType(contentType)
                    .size(file.getSize())
                    .build();

        } catch (IOException ex) {
            log.error("Failed to store uploaded file: {}", ex.getMessage(), ex);
            throw new RuntimeException("Could not store uploaded file. Please try again!", ex);
        }
    }

    private static String extensionFor(String contentType, String defaultName) {
        return switch (contentType == null ? "" : contentType.toLowerCase()) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            case "image/gif" -> ".gif";
            case "video/mp4" -> ".mp4";
            case "video/webm" -> ".webm";
            case "video/quicktime" -> ".mov";
            case "audio/mpeg", "audio/mp3" -> ".mp3";
            case "audio/wav", "audio/x-wav", "audio/wave" -> ".wav";
            case "audio/ogg" -> ".ogg";
            case "audio/aac" -> ".aac";
            case "audio/mp4", "audio/x-m4a" -> ".m4a";
            case "audio/webm" -> ".webm";
            default -> defaultName != null && defaultName.contains(".")
                    ? defaultName.substring(defaultName.lastIndexOf('.'))
                    : "";
        };
    }
}
