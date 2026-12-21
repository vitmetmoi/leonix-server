package com.example.myapp.features.dubbing.dto;

import lombok.*;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DubTranslateRequest {
    private String sourceLanguage;
    private String targetLanguage;

    @Builder.Default
    private String engine = "GOOGLE"; // GOOGLE | LLM | REWRITE

    @Builder.Default
    private Boolean autoRewrite = true;

    private List<DubSegmentDto> segments;
}
