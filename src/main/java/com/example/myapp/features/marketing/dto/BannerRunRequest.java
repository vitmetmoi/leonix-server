package com.example.myapp.features.marketing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BannerRunRequest {
    @NotBlank(message = "Tên sản phẩm cần quảng cáo không được để trống")
    @Size(max = 160, message = "Tên sản phẩm tối đa 160 ký tự")
    private String product;

    @NotBlank(message = "Tên Brand/Shop không được để trống")
    @Size(max = 80, message = "Tên Brand/Shop tối đa 80 ký tự")
    private String brand;

    @Size(max = 500, message = "Mô tả thêm tối đa 500 ký tự")
    private String notes;
}
