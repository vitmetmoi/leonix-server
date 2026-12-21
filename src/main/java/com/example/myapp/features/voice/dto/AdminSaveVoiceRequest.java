package com.example.myapp.features.voice.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminSaveVoiceRequest {
    private Long id;

    @NotBlank(message = "Voice ID không được để trống")
    private String voiceId;

    @NotBlank(message = "Tên giọng đọc không được để trống")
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
}
