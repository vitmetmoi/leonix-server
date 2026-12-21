package com.example.myapp.features.voice.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminBulkVoicesRequest {
    @NotBlank(message = "Loại thao tác bulk không được để trống")
    private String action; // UPSERT | DELETE | TOGGLE_ACTIVE | SET_DEFAULT

    private List<AdminSaveVoiceRequest> items;
    private List<Long> ids;
    private Boolean isActive;
    private Boolean isDefault;
}
