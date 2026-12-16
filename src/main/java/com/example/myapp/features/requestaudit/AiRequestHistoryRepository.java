package com.example.myapp.features.requestaudit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.*;

public interface AiRequestHistoryRepository extends JpaRepository<AiRequestHistory, Long> {
    Optional<AiRequestHistory> findByJobUuid(String jobUuid);
    List<AiRequestHistory> findByCompletedAtBetweenOrderByCompletedAtDesc(LocalDateTime from, LocalDateTime to, Pageable pageable);
    long countByCompletedAtBetween(LocalDateTime from, LocalDateTime to);

    @Query("""
            SELECT h FROM AiRequestHistory h
            WHERE (:serviceType = '' OR UPPER(COALESCE(h.serviceType, '')) = UPPER(:serviceType))
              AND (:modelId = '' OR LOWER(COALESCE(h.modelId, '')) LIKE LOWER(CONCAT('%', :modelId, '%')))
              AND (:query = ''
                   OR LOWER(COALESCE(h.jobUuid, '')) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(COALESCE(h.userEmail, '')) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(COALESCE(h.modelId, '')) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(COALESCE(h.upstreamName, '')) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(COALESCE(h.upstreamEndpoint, '')) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(COALESCE(h.requestEndpoint, '')) LIKE LOWER(CONCAT('%', :query, '%')))
            """)
    Page<AiRequestHistory> searchHistory(
            @Param("query") String query,
            @Param("serviceType") String serviceType,
            @Param("modelId") String modelId,
            Pageable pageable
    );
}
