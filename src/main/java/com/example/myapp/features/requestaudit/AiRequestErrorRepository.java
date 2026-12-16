package com.example.myapp.features.requestaudit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.*;

public interface AiRequestErrorRepository extends JpaRepository<AiRequestError, Long> {
    List<AiRequestError> findByFailedAtBetweenOrderByFailedAtDesc(LocalDateTime from, LocalDateTime to, Pageable pageable);
    long countByFailedAtBetween(LocalDateTime from, LocalDateTime to);
    long countByStageAndFailedAtBetween(String stage, LocalDateTime from, LocalDateTime to);

    @Query("""
            SELECT e FROM AiRequestError e
            WHERE (:serviceType = '' OR UPPER(COALESCE(e.serviceType, '')) = UPPER(:serviceType))
              AND (:stage = '' OR UPPER(COALESCE(e.stage, '')) = UPPER(:stage))
              AND (:query = ''
                   OR LOWER(COALESCE(e.jobUuid, '')) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(COALESCE(e.userEmail, '')) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(COALESCE(e.modelId, '')) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(COALESCE(e.upstreamName, '')) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(COALESCE(e.upstreamEndpoint, '')) LIKE LOWER(CONCAT('%', :query, '%')))
            """)
    Page<AiRequestError> searchErrors(
            @Param("query") String query,
            @Param("serviceType") String serviceType,
            @Param("stage") String stage,
            Pageable pageable
    );
}
