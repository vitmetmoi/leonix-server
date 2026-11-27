package com.example.myapp.features.requestaudit;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import java.time.LocalDateTime;
import java.util.*;

public interface AiRequestErrorRepository extends JpaRepository<AiRequestError, Long> {
    List<AiRequestError> findByFailedAtBetweenOrderByFailedAtDesc(LocalDateTime from, LocalDateTime to, Pageable pageable);
    long countByFailedAtBetween(LocalDateTime from, LocalDateTime to);
    long countByStageAndFailedAtBetween(String stage, LocalDateTime from, LocalDateTime to);
}
