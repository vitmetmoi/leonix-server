package com.example.myapp.features.voice.dto;

import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminSyncVoicesRequest {
    private String endpointUrl;
    private String httpMethod; // GET | POST
    private String apiKey;
    private String headersJson;
    private String requestBodyJson;
    private String defaultLanguage;
    private String defaultGender;
    private String defaultAge;
    private String defaultCategory;
    private Boolean replaceExisting;
    private Boolean markAsDefault;
    private Boolean all;
    private Integer page;
    private Integer pageSize;
    private String search;
}
