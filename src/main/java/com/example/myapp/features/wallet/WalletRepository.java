package com.example.myapp.features.wallet;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface WalletRepository extends JpaRepository<Wallet, Long> {
    Optional<Wallet> findByUserId(Long userId);

    @Query("SELECT w.id FROM Wallet w WHERE w.user.id = :userId")
    Optional<Long> findIdByUserId(@Param("userId") Long userId);

    @Query("SELECT w.balance FROM Wallet w WHERE w.id = :walletId")
    Optional<BigDecimal> findBalanceById(@Param("walletId") Long walletId);

    @Query("SELECT (w.balance - w.reserved) FROM Wallet w WHERE w.user.id = :userId")
    Optional<BigDecimal> findAvailableByUserId(@Param("userId") Long userId);

    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE Wallet w
            SET w.reserved = w.reserved + :amount,
                w.version = w.version + 1,
                w.updatedAt = :now
            WHERE w.user.id = :userId
              AND (w.balance - w.reserved) >= :amount
            """)
    int atomicReserve(@Param("userId") Long userId, @Param("amount") BigDecimal amount, @Param("now") LocalDateTime now);

    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE Wallet w
            SET w.balance = w.balance - :amount,
                w.reserved = CASE WHEN w.reserved >= :amount THEN w.reserved - :amount ELSE 0 END,
                w.version = w.version + 1,
                w.updatedAt = :now
            WHERE w.user.id = :userId
            """)
    int atomicSettle(@Param("userId") Long userId, @Param("amount") BigDecimal amount, @Param("now") LocalDateTime now);

    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE Wallet w
            SET w.reserved = CASE WHEN w.reserved >= :amount THEN w.reserved - :amount ELSE 0 END,
                w.version = w.version + 1,
                w.updatedAt = :now
            WHERE w.user.id = :userId
            """)
    int atomicRefund(@Param("userId") Long userId, @Param("amount") BigDecimal amount, @Param("now") LocalDateTime now);

    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE Wallet w
            SET w.balance = w.balance + :amount,
                w.version = w.version + 1,
                w.updatedAt = :now
            WHERE w.id = :walletId
            """)
    int atomicCreditBalance(@Param("walletId") Long walletId, @Param("amount") BigDecimal amount, @Param("now") LocalDateTime now);
}
