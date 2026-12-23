package com.example.myapp.features.sampleprompt;

import com.example.myapp.features.sampleprompt.dto.SamplePromptRequest;
import com.example.myapp.features.sampleprompt.dto.SamplePromptResponse;
import com.example.myapp.shared.dto.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/admin/sample-prompts")
@RequiredArgsConstructor
public class SamplePromptAdminController {
    private final SamplePromptService service;

    @GetMapping
    public ResponseEntity<ApiResponse<List<SamplePromptResponse>>> list(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String serviceType,
            @RequestParam(required = false) String query
    ) {
        return ResponseEntity.ok(ApiResponse.success(service.list(category, serviceType, query, true)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<SamplePromptResponse>> create(@Valid @RequestBody SamplePromptRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Đã tạo sample prompt", service.create(request)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<SamplePromptResponse>> update(
            @PathVariable Long id,
            @Valid @RequestBody SamplePromptRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.success("Đã cập nhật sample prompt", service.update(id, request)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.ok(ApiResponse.success("Đã xóa sample prompt", null));
    }
}
