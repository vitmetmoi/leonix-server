package com.example.myapp.features.workflow;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AiWorkflowRepository extends JpaRepository<AiWorkflow, Long> {
    List<AiWorkflow> findByUserIdOrderByUpdatedAtDesc(Long userId);
    List<AiWorkflow> findByUserIdAndProjectIdOrderByUpdatedAtDesc(Long userId, Long projectId);
    Optional<AiWorkflow> findByWorkflowUuidAndUserId(String workflowUuid, Long userId);
}
