package com.example.myapp.features.gateway.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AiModelDto {
    private String id;
    private String name;
    private String provider;
    private String providerName;
    private String providerAvatarUrl;
    private String serviceType;
    private String capabilities;
    private String avatarUrl;
    private Boolean isMaintenance;
    private List<AiCapabilityDto> capabilitiesList;
}
