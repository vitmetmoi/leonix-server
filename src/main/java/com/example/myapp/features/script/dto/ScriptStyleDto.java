package com.example.myapp.features.script.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScriptStyleDto {
    private String id;
    private String label;
    private String labelEn;
    private String description;
    private String systemPrompt;
}
