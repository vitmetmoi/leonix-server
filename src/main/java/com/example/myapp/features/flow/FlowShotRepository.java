package com.example.myapp.features.flow;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface FlowShotRepository extends JpaRepository<FlowShot, Long> {
    Optional<FlowShot> findByIdAndStoryboardId(Long id, Long storyboardId);
}
