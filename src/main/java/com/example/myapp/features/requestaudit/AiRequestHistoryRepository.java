package com.example.myapp.features.requestaudit;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.*;

public interface AiRequestHistoryRepository extends JpaRepository<AiRequestHistory, Long> {
    Optional<AiRequestHistory> findByJobUuid(String jobUuid);
    List<AiRequestHistory> findByCompletedAtBetweenOrderByCompletedAtDesc(LocalDateTime from, LocalDateTime to, Pageable pageable);
    long countByCompletedAtBetween(LocalDateTime from, LocalDateTime to);
}
