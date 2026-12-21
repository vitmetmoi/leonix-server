package com.example.myapp.features.marketing.dto;

import com.example.myapp.features.script.dto.ScriptSourceDto;
import lombok.*;

import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BannerBriefResultDto {
    private String draftId;
    private String product;
    private String brand;
    private String notes;
    private String caption;
    private List<String> hashtags;
    private String visualDesignPrompt;
    private List<ScriptSourceDto> sources;
    private BigDecimal costCredits;
}
