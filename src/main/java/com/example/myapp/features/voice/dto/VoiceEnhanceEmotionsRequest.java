package com.example.myapp.features.voice.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VoiceEnhanceEmotionsRequest {
    @NotBlank(message = "Nội dung kịch bản không được để trống")
    private String text;
    private String provider;
    private String modelId;
    private String language;
}
