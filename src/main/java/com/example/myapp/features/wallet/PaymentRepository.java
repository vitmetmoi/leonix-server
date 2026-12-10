package com.example.myapp.features.wallet;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, Long> {
    Optional<Payment> findByPaymentId(String paymentId);
    Optional<Payment> findByPaymentIdAndUserId(String paymentId, Long userId);
    Optional<Payment> findByTransferContent(String transferContent);
    Optional<Payment> findByTransferContentIgnoreCase(String transferContent);
    Optional<Payment> findBySepayId(Long sepayId);
    List<Payment> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "wallet"})
    List<Payment> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @EntityGraph(attributePaths = {"user", "wallet"})
    @Query("SELECT p FROM Payment p WHERE (:status IS NULL OR UPPER(p.status) = UPPER(:status)) ORDER BY p.createdAt DESC")
    List<Payment> findAdminPaymentsByStatus(@Param("status") String status, Pageable pageable);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE Payment p SET p.status = 'COMPLETED' WHERE p.id = :id AND p.status = 'PENDING'")
    int markCompletedIfPending(@Param("id") Long id);

    @Query("SELECT COALESCE(SUM(p.amountVnd), 0) FROM Payment p WHERE p.status = 'COMPLETED' OR p.status = 'SUCCESS'")
    BigDecimal sumTotalSuccessfulPayments();

    long countByStatus(String status);
}
