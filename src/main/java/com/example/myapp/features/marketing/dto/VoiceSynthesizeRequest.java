package com.example.myapp.features.marketing.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VoiceSynthesizeRequest {
    private String provider;
    private String modelId;
    private String voiceId;

    @NotBlank(message = "Nội dung lời đọc không được để trống")
    private String text;

    @Builder.Default
    private String languageCode = "vi";

    @Builder.Default
    private Double speed = 1.0;

    @Builder.Default
    private Double pitch = 0.0;

    private String emotion;

    @Builder.Default
    private Boolean exportSrt = false;

    private Long projectId;
}
