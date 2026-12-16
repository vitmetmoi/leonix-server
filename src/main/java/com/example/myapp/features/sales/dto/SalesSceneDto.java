package com.example.myapp.features.sales.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SalesSceneDto {
    private Integer sceneNumber;
    private String title;
    private String visualPrompt;
    private String voiceoverText;
    private String onScreenText;
    private String cameraDirection;
    private Integer durationSeconds;
    private List<String> referenceImages;
    private String videoJobUuid;
    private String voiceJobUuid;
    private String status;
    private Integer progress;
    private String outputUrl;
    private String rawOutputUrl;
    private Boolean musicMixed;
    private String musicMixError;
    private String errorMessage;
    private BigDecimal costCredits;

    // 6-step Pipeline extensions (Step 2 Duyệt cảnh, Step 3 Storyboard, Step 5 QA)
    private Boolean approved;
    private String stillPrompt;
    private String stillJobUuid;
    private String stillImageUrl;
    private String stillStatus;
    private Boolean stillApproved;
    private String qaStatus;
    private String lastFrameUrl;
    private String ttsAudioUrl;
}
