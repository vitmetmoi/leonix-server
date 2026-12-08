package com.example.myapp.features.admin.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class UpstreamModelItem {

    @JsonAlias({"id", "model_id", "modelId"})
    private String id;

    private String name;

    private String provider;

    @JsonAlias({"type", "serviceType", "service_type"})
    private String type;

    @JsonAlias({"caps", "capabilities"})
    private JsonNode caps;

    @JsonAlias({"avatar", "avatarUrl", "avatar_url", "feature_image", "featureImage", "image", "image_url", "imageUrl", "preview_url", "previewUrl", "thumbnail", "thumbnail_url", "thumbnailUrl", "cover_url", "icon"})
    private String avatarUrl;

    @JsonAlias({"is_active", "isActive"})
    private Object isActive;

    @JsonAlias({"is_maintenance", "isMaintenance"})
    private Object isMaintenance;

    @JsonAlias({"display_order", "displayOrder"})
    private Integer displayOrder;
}
