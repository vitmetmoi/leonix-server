package com.example.myapp.features.marketing;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WorkspaceRunRepository extends JpaRepository<WorkspaceRun, Long> {
    Optional<WorkspaceRun> findByRunUuidAndUserId(String runUuid, Long userId);
    List<WorkspaceRun> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);
}
