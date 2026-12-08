package com.example.myapp.features.voice.dto;

import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminBulkVoicesResponse {
    private int created;
    private int updated;
    private int deleted;
    private int skipped;
}
