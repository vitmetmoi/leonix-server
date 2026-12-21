package com.example.myapp.features.sales.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MixSalesAudioRequest {
    private Map<String, Object> musicTrack;
    private Double bgmVolume;
    private List<Integer> sceneNumbers;
}
