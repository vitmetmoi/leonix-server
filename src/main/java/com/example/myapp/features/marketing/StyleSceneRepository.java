package com.example.myapp.features.marketing;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StyleSceneRepository extends JpaRepository<StyleScene, Long> {
    List<StyleScene> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);
    Optional<StyleScene> findBySceneUuidAndUserId(String sceneUuid, Long userId);
}
