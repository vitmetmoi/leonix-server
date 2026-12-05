package com.example.myapp.features.script.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminScriptHistoryPageResponse {
    private List<ScriptHistoryResponse> items;
    private long totalItems;
    private int totalPages;
    private int page;
    private int size;
    private long totalRequests;
    private long completedCount;
    private long failedCount;
    private BigDecimal totalRevenueCredits;
}
