package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.shared.dto.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/studio/faceless")
@RequiredArgsConstructor
public class FacelessController {

    private final AuthService authService;
    private final FacelessScriptService facelessScriptService;

    @PostMapping("/assist")
    public ResponseEntity<ApiResponse<WorkspaceRunDto>> assistScript(@Valid @RequestBody AssistRequest request) {
        User user = authService.getCurrentUser();
        WorkspaceRunDto run = facelessScriptService.startScriptAssistRun(user, request.getTopic());
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.success("AI đang soạn kịch bản Faceless", run));
    }

    @Data
    public static class AssistRequest {
        @NotBlank(message = "Vui lòng nhập chủ đề hoặc ý tưởng")
        private String topic;
    }
}
