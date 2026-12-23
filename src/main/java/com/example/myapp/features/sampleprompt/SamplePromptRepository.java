package com.example.myapp.features.sampleprompt;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SamplePromptRepository extends JpaRepository<SamplePrompt, Long> {
    @Query("SELECT p FROM SamplePrompt p WHERE " +
            "(:category = '' OR LOWER(p.category) = :category) AND " +
            "(:serviceType = '' OR LOWER(p.serviceType) = :serviceType) AND " +
            "(:query = '' OR LOWER(p.title) LIKE CONCAT('%', :query, '%') OR LOWER(p.prompt) LIKE CONCAT('%', :query, '%')) AND " +
            "(:includeUnpublished = TRUE OR p.isPublished = TRUE) " +
            "ORDER BY p.displayOrder ASC, p.createdAt DESC")
    List<SamplePrompt> search(
            @Param("category") String category,
            @Param("serviceType") String serviceType,
            @Param("query") String query,
            @Param("includeUnpublished") boolean includeUnpublished
    );
}
