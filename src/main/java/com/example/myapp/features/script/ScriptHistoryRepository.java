package com.example.myapp.features.script;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ScriptHistoryRepository extends JpaRepository<ScriptHistory, Long> {

    Optional<ScriptHistory> findByRequestUuid(String requestUuid);

    List<ScriptHistory> findByRequestUuidIn(Collection<String> requestUuids);

    Optional<ScriptHistory> findByRequestUuidAndUserId(String requestUuid, Long userId);

    List<ScriptHistory> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    @Query("""
            SELECT h FROM ScriptHistory h
            WHERE (:status IS NULL OR :status = '' OR h.status = :status)
              AND (:narrationStyle IS NULL OR :narrationStyle = '' OR h.narrationStyle = :narrationStyle)
              AND (:query IS NULL OR :query = ''
                   OR LOWER(h.userEmail) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(h.story) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(COALESCE(h.generatedTitle, '')) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(h.requestUuid) LIKE LOWER(CONCAT('%', :query, '%')))
            ORDER BY h.createdAt DESC
            """)
    Page<ScriptHistory> searchAdminHistory(
            @Param("query") String query,
            @Param("status") String status,
            @Param("narrationStyle") String narrationStyle,
            Pageable pageable
    );

    long countByStatus(String status);

    @Query("SELECT COALESCE(SUM(h.costCredits), 0) FROM ScriptHistory h WHERE h.status = 'COMPLETED'")
    BigDecimal sumCompletedRevenue();
}
