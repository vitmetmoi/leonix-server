package com.example.myapp.features.voice.dto;

import lombok.*;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminSyncVoicesResponse {
    private String providerId;
    private String sourceUrl;
    private int fetchedCount;
    private int createdCount;
    private int updatedCount;
    private int skippedCount;
    private List<AdminVoiceDto> voices;
}
