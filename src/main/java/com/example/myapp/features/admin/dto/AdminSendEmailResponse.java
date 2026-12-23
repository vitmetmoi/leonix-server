package com.example.myapp.features.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminSendEmailResponse {
    private int requestedCount;
    private int sentCount;
    private int failedCount;

    @Builder.Default
    private List<String> failedRecipients = new ArrayList<>();
}
