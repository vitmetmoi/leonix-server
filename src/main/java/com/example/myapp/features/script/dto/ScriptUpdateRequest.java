package com.example.myapp.features.script.dto;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScriptUpdateRequest {

    @Size(max = 300, message = "Tiêu đề tối đa 300 ký tự.")
    private String title;

    @Size(max = 50000, message = "Nội dung kịch bản quá dài.")
    private String script;
}
