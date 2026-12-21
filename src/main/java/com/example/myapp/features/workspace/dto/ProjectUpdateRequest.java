package com.example.myapp.features.workspace.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProjectUpdateRequest {
    private String name;
    private String kind;

    @JsonAlias("coverImageUrl")
    private String coverUrl;
    private String description;
}
