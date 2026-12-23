package com.example.myapp.features.sampleprompt;

import com.example.myapp.features.sampleprompt.dto.SamplePromptResponse;
import com.example.myapp.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/sample-prompts")
@RequiredArgsConstructor
public class SamplePromptController {
    private final SamplePromptService service;

    @GetMapping
    public ResponseEntity<ApiResponse<List<SamplePromptResponse>>> list(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String serviceType,
            @RequestParam(required = false) String query
    ) {
        return ResponseEntity.ok(ApiResponse.success(service.list(category, serviceType, query, false)));
    }
}
