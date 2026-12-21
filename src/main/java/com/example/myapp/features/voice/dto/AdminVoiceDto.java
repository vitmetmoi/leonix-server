package com.example.myapp.features.voice.dto;

import lombok.*;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminVoiceDto {
    private Long id;
    private String providerId;
    private String voiceId;
    private String name;
    private String language;
    private String gender;
    private String age;
    private String category;
    private String tag;
    private String description;
    private String previewUrl;
    private String previewImageUrl;
    private Double defaultSpeed;
    private Integer defaultPitch;
    private Boolean isDefault;
    private Boolean isActive;
    private Integer sortOrder;
    private String source;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
