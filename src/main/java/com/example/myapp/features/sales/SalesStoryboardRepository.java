package com.example.myapp.features.sales;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SalesStoryboardRepository extends JpaRepository<SalesStoryboard, Long> {
    List<SalesStoryboard> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);
    Optional<SalesStoryboard> findByStoryboardUuidAndUserId(String storyboardUuid, Long userId);
    Optional<SalesStoryboard> findByStoryboardUuid(String storyboardUuid);
    List<SalesStoryboard> findByScenesJsonContaining(String jobUuid);

    long countByStatus(String status);

    @Query("""
            SELECT s FROM SalesStoryboard s JOIN s.user u
            WHERE (:status IS NULL OR :status = '' OR UPPER(s.status) = UPPER(:status))
              AND (:step IS NULL OR :step = '' OR LOWER(s.currentStep) = LOWER(:step))
              AND (:generatedBy IS NULL OR :generatedBy = '' OR UPPER(s.generatedBy) = UPPER(:generatedBy))
              AND (:query IS NULL OR :query = ''
                   OR LOWER(u.email) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(s.storyboardUuid) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(COALESCE(s.productName, '')) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(COALESCE(s.videoModelId, '')) LIKE LOWER(CONCAT('%', :query, '%')))
            ORDER BY s.createdAt DESC
            """)
    Page<SalesStoryboard> searchAdminStoryboards(
            @Param("query") String query,
            @Param("status") String status,
            @Param("step") String step,
            @Param("generatedBy") String generatedBy,
            Pageable pageable
    );
}
