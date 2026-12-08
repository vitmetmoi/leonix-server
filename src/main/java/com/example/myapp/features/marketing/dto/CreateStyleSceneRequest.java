package com.example.myapp.features.marketing.dto;

import jakarta.validation.constraints.*;
import lombok.*;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateStyleSceneRequest {
    @NotBlank(message = "Vui lòng chọn phong cách")
    private String templateId;

    private String templateName;
    private String templateBlurb;
    private String templateGenre;
    private List<String> templateTechniques;

    @NotBlank(message = "Nhập nội dung cho video (ít nhất vài câu).")
    @Size(min = 8, max = 2000, message = "Nội dung video cần từ 8 đến 2000 ký tự")
    private String content;

    @Builder.Default
    @Min(5)
    @Max(60)
    private Integer duration = 8;

    @Builder.Default
    private Boolean music = true;

    @Builder.Default
    private Boolean sfx = true;

    private String musicTrackId;
}
