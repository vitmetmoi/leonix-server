package com.example.myapp.features.sampleprompt;

import com.example.myapp.features.sampleprompt.dto.SamplePromptRequest;
import com.example.myapp.features.sampleprompt.dto.SamplePromptResponse;

import java.util.List;

public interface SamplePromptService {
    List<SamplePromptResponse> list(String category, String serviceType, String query, boolean includeUnpublished);
    SamplePromptResponse create(SamplePromptRequest request);
    SamplePromptResponse update(Long id, SamplePromptRequest request);
    void delete(Long id);
}
