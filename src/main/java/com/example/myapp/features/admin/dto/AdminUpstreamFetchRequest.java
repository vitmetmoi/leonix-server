package com.example.myapp.features.admin.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminUpstreamFetchRequest {

    @NotBlank(message = "URL API upstream không được để trống")
    private String url;

    private String apiKey;
}
