package com.example.myapp.features.dubbing.dto;

import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DubTranscribeRequest {
    private String mediaUrl;
    private String sourceLanguage; // "auto" or ISO code
    private String engine; // "whisper" | "srt"
    private String srtContent;
    private Double durationSeconds;
}
