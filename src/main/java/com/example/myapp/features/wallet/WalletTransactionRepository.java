package com.example.myapp.features.wallet;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface WalletTransactionRepository extends JpaRepository<WalletTransaction, Long> {
    Page<WalletTransaction> findByWalletIdOrderByCreatedAtDesc(Long walletId, Pageable pageable);
    List<WalletTransaction> findByWalletIdOrderByCreatedAtDesc(Long walletId);
    boolean existsByWalletIdAndTransactionTypeAndReferenceTypeAndReferenceId(
            Long walletId, String transactionType, String referenceType, String referenceId);
}
