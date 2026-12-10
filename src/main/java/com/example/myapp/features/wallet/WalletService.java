package com.example.myapp.features.wallet;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.wallet.dto.*;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;

public interface WalletService {
    Wallet getOrCreateWallet(User user);
    WalletResponse getWalletResponse(User user);
    PaymentConfigResponse getPaymentConfig();
    PaymentResponse createDeposit(User user, DepositCreateRequest request);
    PaymentResponse getPayment(String paymentId);
    PaymentResponse getPaymentForUser(User user, String paymentId);
    List<PaymentResponse> listUserPayments(User user, Pageable pageable);
    PaymentResponse cancelPayment(User user, String paymentId);
    PaymentResponse processWebhook(WebhookPaymentRequest request);
    PaymentResponse processSepayWebhook(SepayWebhookRequest request);
    void reserveCredits(User user, BigDecimal amount, String jobUuid);
    void settleCredits(User user, BigDecimal amount, String jobUuid);
    void refundCredits(User user, BigDecimal amount, String jobUuid);
    List<TransactionResponse> listTransactions(User user, Pageable pageable);
}
