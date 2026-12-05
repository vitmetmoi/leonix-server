package com.example.myapp.features.script.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScriptGenerateRequest {

    @NotBlank(message = "Vui lòng nhập câu chuyện hoặc ý tưởng của bạn.")
    @Size(max = 12000, message = "Câu chuyện tối đa 12.000 ký tự.")
    private String story;

    @NotBlank(message = "Vui lòng chọn phong cách kể.")
    private String narrationStyle;

    @Size(max = 4000, message = "Prompt phong cách tối đa 4.000 ký tự.")
    private String narrationStylePrompt;

    @Builder.Default
    private String language = "vi";
}
