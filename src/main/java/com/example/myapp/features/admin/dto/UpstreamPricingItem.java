package com.example.myapp.features.admin.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class UpstreamPricingItem {

    private Long id;

    @JsonAlias({"service_type", "serviceType"})
    private String serviceType;

    @JsonAlias({"model", "modelId", "model_id"})
    private String model;

    @JsonAlias({"input_mode", "inputMode", "capabilityCode", "capability_code"})
    private String inputMode;

    private String duration;

    private String resolution;

    @JsonAlias({"price_unit", "priceUnit"})
    private String priceUnit;

    @JsonAlias({"sell_price", "sellPrice"})
    private BigDecimal sellPrice;

    @JsonAlias({"cost_price", "costPrice"})
    private BigDecimal costPrice;
}
