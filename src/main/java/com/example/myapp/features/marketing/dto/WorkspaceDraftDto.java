package com.example.myapp.features.marketing.dto;

import lombok.*;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WorkspaceDraftDto {
    private String workspaceKey;
    private Long projectId;
    private Object draft;
    private LocalDateTime updatedAt;
}
