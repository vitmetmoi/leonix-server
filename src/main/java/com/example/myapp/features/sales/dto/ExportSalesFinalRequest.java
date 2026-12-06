package com.example.myapp.features.sales.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ExportSalesFinalRequest {
    private Map<String, Object> musicTrack;
    private Double bgmVolume;
}
