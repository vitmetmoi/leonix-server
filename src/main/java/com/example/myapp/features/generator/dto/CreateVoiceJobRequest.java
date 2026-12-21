package com.example.myapp.features.generator.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateVoiceJobRequest {
    @NotBlank(message = "Model không được để trống")
    @JsonAlias({"modelId"})
    private String model;

    @NotBlank(message = "Nội dung văn bản không được để trống")
    @JsonAlias({"prompt"})
    private String text;

    private String provider;

    private String voiceId;

    @Builder.Default
    @JsonAlias({"languageCode"})
    private String language = "vi";

    @Builder.Default
    private Double speed = 1.0;

    @Builder.Default
    private Double pitch = 1.0;

    @Builder.Default
    @JsonAlias({"exportTranscript"})
    private Boolean exportSrt = false;

    private String emotion;

    private String name;

    private Map<String, Object> voiceSettings;

    private BigDecimal confirmSellCredits;

    private Long projectId;
}
