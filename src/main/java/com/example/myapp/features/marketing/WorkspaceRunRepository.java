package com.example.myapp.features.marketing;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface WorkspaceRunRepository extends JpaRepository<WorkspaceRun, Long> {
    Optional<WorkspaceRun> findByRunUuid(String runUuid);
    Optional<WorkspaceRun> findByRunUuidAndUserId(String runUuid, Long userId);
    List<WorkspaceRun> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);
    List<WorkspaceRun> findByUserIdAndKindInOrderByCreatedAtDesc(Long userId, Collection<String> kinds, Pageable pageable);
    List<WorkspaceRun> findByStatusIn(Collection<String> statuses);
    List<WorkspaceRun> findByStatusInAndUpdatedAtBefore(Collection<String> statuses, LocalDateTime cutoff);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE WorkspaceRun r
            SET r.status = :nextStatus,
                r.stage = :nextStage,
                r.resultJson = :resultJson,
                r.errorMessage = :errorMessage,
                r.refunded = :refunded,
                r.finishedAt = :now,
                r.updatedAt = :now
            WHERE r.runUuid = :runUuid
              AND r.status IN ('RUNNING', 'QUEUED')
            """)
    int transitionActiveRun(
            @Param("runUuid") String runUuid,
            @Param("nextStatus") String nextStatus,
            @Param("nextStage") String nextStage,
            @Param("resultJson") String resultJson,
            @Param("errorMessage") String errorMessage,
            @Param("refunded") boolean refunded,
            @Param("now") LocalDateTime now
    );

    @Query("""
            SELECT r FROM WorkspaceRun r JOIN r.user u
            WHERE (:kind IS NULL OR :kind = '' OR r.kind = :kind)
              AND (:kindsEmpty = true OR r.kind IN :kinds)
              AND (:status IS NULL OR :status = '' OR r.status = :status)
              AND (:query IS NULL OR :query = ''
                   OR LOWER(u.email) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(r.runUuid) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(COALESCE(r.errorMessage, '')) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(COALESCE(r.inputJson, '')) LIKE LOWER(CONCAT('%', :query, '%')))
            ORDER BY r.createdAt DESC
            """)
    Page<WorkspaceRun> searchAdminRuns(
            @Param("query") String query,
            @Param("kind") String kind,
            @Param("kinds") Collection<String> kinds,
            @Param("kindsEmpty") boolean kindsEmpty,
            @Param("status") String status,
            Pageable pageable
    );

    long countByKindIn(Collection<String> kinds);

    long countByKindInAndStatus(Collection<String> kinds, String status);
}
