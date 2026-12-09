package com.example.myapp.features.dubbing.dto;

import com.example.myapp.features.voice.dto.VoiceCatalogDto;
import lombok.*;

import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DubConfigDto {
    private boolean ffmpegAvailable;
    private boolean sttConfigured;
    private String sttEndpointUrl;
    private String sttModel;
    private BigDecimal sttCostPerMinute;
    private List<VoiceCatalogDto.LanguageDto> languages;
}
