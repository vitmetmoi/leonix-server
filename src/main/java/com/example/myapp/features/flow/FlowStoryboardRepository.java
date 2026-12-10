package com.example.myapp.features.flow;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FlowStoryboardRepository extends JpaRepository<FlowStoryboard, Long> {
    List<FlowStoryboard> findByUserIdOrderByUpdatedAtDesc(Long userId);
    List<FlowStoryboard> findByUserIdAndProjectIdOrderByUpdatedAtDesc(Long userId, Long projectId);
    Optional<FlowStoryboard> findByIdAndUserId(Long id, Long userId);
}
