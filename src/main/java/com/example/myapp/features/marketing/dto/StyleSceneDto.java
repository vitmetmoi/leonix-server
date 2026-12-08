package com.example.myapp.features.marketing.dto;

import lombok.*;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StyleSceneDto {
    private String sceneUuid;
    private String templateId;
    private String templateName;
    private String title;
    private String contentText;
    private Integer durationSeconds;
    private Boolean musicEnabled;
    private Boolean sfxEnabled;
    private String musicTrackId;
    private String htmlCode;
    private Integer repairsLeft;
    private String exportedClipUrl;
    private String status;
    private LocalDateTime createdAt;
}
