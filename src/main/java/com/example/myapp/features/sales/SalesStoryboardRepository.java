package com.example.myapp.features.sales;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SalesStoryboardRepository extends JpaRepository<SalesStoryboard, Long> {
    List<SalesStoryboard> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);
    Optional<SalesStoryboard> findByStoryboardUuidAndUserId(String storyboardUuid, Long userId);
    List<SalesStoryboard> findByScenesJsonContaining(String jobUuid);
}
