package com.example.myapp.features.auth;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ForgotPasswordHistoryRepository extends JpaRepository<ForgotPasswordHistory, Long> {
    Optional<ForgotPasswordHistory> findByToken(String token);
    List<ForgotPasswordHistory> findByEmailOrderByCreatedAtDesc(String email);
}
