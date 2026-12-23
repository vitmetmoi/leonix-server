package com.example.myapp.features.sampleprompt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SamplePromptResponse {
    private Long id;
    private String title;
    private String category;
    private String serviceType;
    private String prompt;
    private String modelName;
    private String aspectRatio;
    private String mediaUrl;
    private String mediaType;
    private String sourceUrl;
    private String sourcePageUrl;
    private String workbenchUrl;
    private String sourceAuthor;
    private String sourceLicense;
    private String slug;
    private Boolean isPublished;
    private Integer displayOrder;
    private Integer likesCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
