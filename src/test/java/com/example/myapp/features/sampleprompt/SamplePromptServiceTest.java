package com.example.myapp.features.sampleprompt;

import com.example.myapp.features.sampleprompt.dto.SamplePromptRequest;
import com.example.myapp.features.sampleprompt.dto.SamplePromptResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SamplePromptServiceTest {
    @Mock
    private SamplePromptRepository repository;

    @InjectMocks
    private SamplePromptServiceImpl service;

    @Test
    void createsPublishedSamplePromptWithNormalizedCatalogFields() {
        SamplePrompt saved = SamplePrompt.builder().id(7L).build();
        when(repository.save(any(SamplePrompt.class))).thenAnswer(invocation -> {
            SamplePrompt prompt = invocation.getArgument(0);
            prompt.setId(7L);
            return prompt;
        });

        SamplePromptResponse result = service.create(SamplePromptRequest.builder()
                .title("  Example  ").category("UGC").serviceType("video")
                .prompt("full prompt").slug("example").mediaType("video").build());

        assertEquals("Example", result.getTitle());
        assertEquals("ugc", result.getCategory());
        assertEquals("VIDEO", result.getServiceType());
        assertTrue(result.getIsPublished());
        verify(repository).save(any(SamplePrompt.class));
    }

    @Test
    void listNormalizesNullAndMixedCaseFiltersBeforeRepositoryQuery() {
        when(repository.search(any(), any(), any(), eq(false))).thenReturn(List.of());

        service.list(null, " Video ", null, false);

        verify(repository).search(eq(""), eq("video"), eq(""), eq(false));
    }

    @Test
    void updatesExistingSamplePromptAndPreservesItsId() {
        SamplePrompt existing = SamplePrompt.builder().id(9L).title("Old").slug("old").build();
        when(repository.findById(9L)).thenReturn(Optional.of(existing));
        when(repository.save(any(SamplePrompt.class))).thenAnswer(invocation -> invocation.getArgument(0));

        SamplePromptResponse result = service.update(9L, SamplePromptRequest.builder()
                .title("New").category("comic-drama").serviceType("IMAGE")
                .prompt("updated").slug("new").isPublished(false).build());

        assertEquals(9L, result.getId());
        assertEquals("New", result.getTitle());
        assertEquals(false, result.getIsPublished());
        verify(repository).save(existing);
    }
}
