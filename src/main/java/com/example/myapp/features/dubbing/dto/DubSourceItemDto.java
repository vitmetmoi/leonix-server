package com.example.myapp.features.dubbing.dto;

import lombok.*;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DubSourceItemDto {
    private Long id;
    private String jobUuid;
    private String title;
    private String serviceType;
    private String model;
    private String mediaUrl;
    private Double durationSeconds;
    private LocalDateTime createdAt;
}
