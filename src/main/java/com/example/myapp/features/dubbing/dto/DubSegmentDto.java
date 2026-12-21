package com.example.myapp.features.dubbing.dto;

import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DubSegmentDto {
    private int index;
    private double startSec;
    private double endSec;
    private String sourceText;
    private String translatedText;
}
