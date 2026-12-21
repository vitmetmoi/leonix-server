package com.example.myapp.features.dubbing.dto;

import lombok.*;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DubTranslateResponse {
    private String engineUsed;
    private List<DubSegmentDto> segments;
}
