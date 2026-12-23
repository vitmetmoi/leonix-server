package com.example.myapp.features.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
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
public class AdminSendEmailRequest {

    @NotEmpty(message = "Vui lòng chọn ít nhất một người dùng")
    @Size(max = 200, message = "Mỗi lần chỉ có thể gửi tối đa 200 người dùng")
    @Builder.Default
    private List<Long> userIds = new ArrayList<>();

    @NotBlank(message = "Tiêu đề email không được để trống")
    @Size(max = 200, message = "Tiêu đề email không được vượt quá 200 ký tự")
    private String subject;

    @NotBlank(message = "Nội dung email không được để trống")
    @Size(max = 20000, message = "Nội dung email không được vượt quá 20.000 ký tự")
    private String body;
}
