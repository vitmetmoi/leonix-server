package com.example.myapp.features.wallet;

import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.mail.EmailService;
import com.example.myapp.features.wallet.dto.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class WalletServiceImpl implements WalletService {

    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Pattern TRANSFER_CODE_PATTERN =
            Pattern.compile("(?:^|[^A-Z0-9])(LN_?\\d+X_?[A-Z0-9]{4,12})(?:$|[^A-Z0-9])", Pattern.CASE_INSENSITIVE);

    private final WalletRepository walletRepository;
    private final PaymentRepository paymentRepository;
    private final WalletTransactionRepository walletTransactionRepository;
    private final EmailService emailService;

    @Value("${app.payment.bank-code:MBBank}")
    private String configuredBankCode;

    @Value("${app.payment.account-number:9615129999}")
    private String configuredAccountNumber;

    @Value("${app.payment.account-name:LEONIX STUDIO}")
    private String configuredAccountName;

    @Value("${app.payment.sepay-api-key:}")
    private String configuredSepayApiKey;

    @Value("${app.payment.expire-minutes:30}")
    private int expireMinutes;

    @Override
    @Transactional
    public Wallet getOrCreateWallet(User user) {
        return walletRepository.findByUserId(user.getId())
                .orElseGet(() -> {
                    log.info("Initializing new wallet for user ID: {}", user.getId());
                    Wallet newWallet = Wallet.builder()
                            .user(user)
                            .balance(BigDecimal.ZERO)
                            .reserved(BigDecimal.ZERO)
                            .build();
                    return walletRepository.save(newWallet);
                });
    }

    @Override
    @Transactional
    public WalletResponse getWalletResponse(User user) {
        Wallet wallet = getOrCreateWallet(user);
        return WalletResponse.builder()
                .id(wallet.getId())
                .balance(wallet.getBalance())
                .reserved(wallet.getReserved())
                .available(wallet.getAvailable())
                .updatedAt(wallet.getUpdatedAt())
                .build();
    }

    @Override
    public PaymentConfigResponse getPaymentConfig() {
        return PaymentConfigResponse.builder()
                .bankCode(configuredBankCode)
                .accountNumber(configuredAccountNumber)
                .accountName(configuredAccountName)
                .expireMinutes(Math.max(5, expireMinutes))
                .sepayWebhookConfigured(StringUtils.hasText(configuredSepayApiKey))
                .build();
    }

    @Override
    @Transactional
    public PaymentResponse createDeposit(User user, DepositCreateRequest request) {
        Wallet wallet = getOrCreateWallet(user);
        String paymentId = "pay_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String transferContent = generateUniqueTransferCode(user.getId());

        BigDecimal amount = request.getAmountVnd().setScale(0, RoundingMode.HALF_UP);
        BigDecimal credits = amount; // 1 VND = 1 Credit

        String cleanAccount = configuredAccountNumber != null ? configuredAccountNumber.replace(" ", "") : "";
        String bank = configuredBankCode != null ? configuredBankCode.trim() : "MBBank";
        String qrUrl = buildSepayQrUrl(bank, cleanAccount, amount, transferContent);

        int safeExpireMins = Math.max(5, expireMinutes);
        Payment payment = Payment.builder()
                .paymentId(paymentId)
                .user(user)
                .wallet(wallet)
                .amountVnd(amount)
                .credits(credits)
                .paymentMethod(request.getPaymentMethod() != null ? request.getPaymentMethod() : "SEPAY_VIETQR")
                .transferContent(transferContent)
                .bankCode(bank)
                .accountNumber(cleanAccount)
                .accountName(configuredAccountName)
                .qrUrl(qrUrl)
                .status("PENDING")
                .expiredAt(LocalDateTime.now().plusMinutes(safeExpireMins))
                .build();

        Payment saved = paymentRepository.save(payment);
        log.info("Created SePay deposit order: paymentId={}, amount={}, transferContent={}",
                paymentId, amount, transferContent);

        return mapToPaymentResponse(saved);
    }

    @Override
    @Transactional
    public PaymentResponse getPayment(String paymentId) {
        Payment payment = paymentRepository.findByPaymentId(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "paymentId", paymentId));
        expireIfStale(payment);
        return mapToPaymentResponse(payment);
    }

    @Override
    @Transactional
    public PaymentResponse getPaymentForUser(User user, String paymentId) {
        Payment payment = paymentRepository.findByPaymentIdAndUserId(paymentId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "paymentId", paymentId));
        expireIfStale(payment);
        return mapToPaymentResponse(payment);
    }

    @Override
    @Transactional
    public List<PaymentResponse> listUserPayments(User user, Pageable pageable) {
        List<Payment> rows = paymentRepository.findByUserIdOrderByCreatedAtDesc(user.getId(), pageable);
        rows.forEach(this::expireIfStale);
        return rows.stream().map(this::mapToPaymentResponse).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public PaymentResponse cancelPayment(User user, String paymentId) {
        Payment payment = paymentRepository.findByPaymentIdAndUserId(paymentId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "paymentId", paymentId));
        if ("COMPLETED".equals(payment.getStatus()) || "SUCCESS".equals(payment.getStatus())) {
            throw new IllegalStateException("Đơn thanh toán đã hoàn tất, không thể hủy.");
        }
        if (!"CANCELLED".equals(payment.getStatus())) {
            payment.setStatus("CANCELLED");
            payment = paymentRepository.save(payment);
        }
        return mapToPaymentResponse(payment);
    }

    @Override
    @Transactional
    public PaymentResponse processWebhook(WebhookPaymentRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Webhook body is empty");
        }
        SepayWebhookRequest sepayReq = SepayWebhookRequest.builder()
                .gateway(request.getBankCode() != null ? request.getBankCode() : configuredBankCode)
                .content(request.getTransferContent())
                .code(request.getTransferContent())
                .transferType("in")
                .transferAmount(request.getAmount() != null ? request.getAmount().doubleValue() : null)
                .accountNumber(configuredAccountNumber)
                .referenceCode(request.getGatewayTransactionId())
                .description("Manual/legacy webhook")
                .build();
        return processSepayWebhook(sepayReq);
    }

    @Override
    @Transactional
    public PaymentResponse processSepayWebhook(SepayWebhookRequest webhookRequest) {
        if (webhookRequest == null) {
            throw new IllegalArgumentException("Webhook body is empty");
        }
        log.info("Processing SePay webhook: sepayId={}, content={}, amount={}, transferType={}",
                webhookRequest.getId(), webhookRequest.getContent(),
                webhookRequest.getTransferAmount(), webhookRequest.getTransferType());

        // 1. Idempotency by SePay transaction ID
        if (webhookRequest.getId() != null) {
            Optional<Payment> existingBySepay = paymentRepository.findBySepayId(webhookRequest.getId());
            if (existingBySepay.isPresent()) {
                log.info("SePay webhook already processed (idempotent hit): sepayId={}", webhookRequest.getId());
                return mapToPaymentResponse(existingBySepay.get());
            }
        }

        // 2. Validate transfer type must be incoming ("in")
        if (!"in".equalsIgnoreCase(webhookRequest.getTransferType())) {
            log.warn("Rejected SePay webhook: transferType is not 'in', got '{}'", webhookRequest.getTransferType());
            throw new IllegalArgumentException("Only incoming transfers are accepted");
        }

        // 3. Validate receiving account number matches configured account (when both present)
        if (StringUtils.hasText(configuredAccountNumber) && StringUtils.hasText(webhookRequest.getAccountNumber())) {
            String normalizedIncoming = webhookRequest.getAccountNumber().replace(" ", "");
            String normalizedConfigured = configuredAccountNumber.replace(" ", "");
            if (!normalizedIncoming.equals(normalizedConfigured)) {
                log.warn("Rejected SePay webhook: account number '{}' does not match configured '{}'",
                        webhookRequest.getAccountNumber(), configuredAccountNumber);
                throw new IllegalArgumentException("Account number mismatch");
            }
        }

        // 4. Extract transfer code from content (or code field fallback)
        String extractedCode = extractTransferCode(webhookRequest.getContent());
        if (extractedCode == null && StringUtils.hasText(webhookRequest.getCode())) {
            extractedCode = extractTransferCode(webhookRequest.getCode());
        }
        if (extractedCode == null) {
            log.warn("Rejected SePay webhook: no valid transfer code found in content='{}'", webhookRequest.getContent());
            throw new IllegalArgumentException("No valid payment transfer code found in content");
        }
        final String transferCode = extractedCode;

        Optional<Payment> paymentOpt = paymentRepository.findByTransferContentIgnoreCase(transferCode);
        if (paymentOpt.isEmpty() && transferCode.contains("_")) {
            paymentOpt = paymentRepository.findByTransferContentIgnoreCase(transferCode.replace("_", ""));
        }
        Payment payment = paymentOpt.orElseThrow(() ->
                new IllegalArgumentException("Payment not found for transfer code: " + transferCode));

        // 5. Idempotency by payment status / status guards
        if ("COMPLETED".equals(payment.getStatus()) || "SUCCESS".equals(payment.getStatus())) {
            log.info("Payment {} already completed, skipping duplicate webhook.", payment.getPaymentId());
            return mapToPaymentResponse(payment);
        }
        expireIfStale(payment);
        if (!"PENDING".equals(payment.getStatus())) {
            log.warn("Rejected SePay webhook: payment {} status is {} (not PENDING)",
                    payment.getPaymentId(), payment.getStatus());
            throw new IllegalArgumentException("Payment is not in PENDING status: " + payment.getStatus());
        }

        // 6. Validate amount >= expected amount (integer VND rounding)
        if (webhookRequest.getTransferAmount() == null) {
            throw new IllegalArgumentException("Transfer amount is required");
        }
        BigDecimal incomingAmount = BigDecimal.valueOf(webhookRequest.getTransferAmount())
                .setScale(0, RoundingMode.HALF_UP);
        BigDecimal expectedAmount = payment.getAmountVnd().setScale(0, RoundingMode.HALF_UP);
        if (incomingAmount.compareTo(expectedAmount) < 0) {
            log.warn("Rejected SePay webhook: incoming amount {} < expected {} for payment {}",
                    incomingAmount, expectedAmount, payment.getPaymentId());
            throw new IllegalArgumentException("Transfer amount is less than payment amount");
        }

        // 7. Atomically transition PENDING -> COMPLETED to prevent concurrent double credit
        int transitioned = paymentRepository.markCompletedIfPending(payment.getId());
        if (transitioned == 0) {
            Payment refreshed = paymentRepository.findByPaymentId(payment.getPaymentId()).orElse(payment);
            log.info("Concurrent webhook already transitioned payment {}", payment.getPaymentId());
            return mapToPaymentResponse(refreshed);
        }

        payment.setStatus("COMPLETED");
        payment.setSepayId(webhookRequest.getId());
        payment.setGateway(webhookRequest.getGateway());
        payment.setCode(webhookRequest.getCode());
        payment.setReferenceCode(webhookRequest.getReferenceCode());
        payment.setTransferType(webhookRequest.getTransferType());
        payment.setAccumulated(webhookRequest.getAccumulated() != null
                ? BigDecimal.valueOf(webhookRequest.getAccumulated()).setScale(2, RoundingMode.HALF_UP) : null);
        payment.setSubAccount(webhookRequest.getSubAccount());
        payment.setTransactionDate(webhookRequest.getTransactionDate());
        payment.setRawContent(webhookRequest.getContent());
        payment.setDescription(webhookRequest.getDescription());
        payment.setGatewayTransactionId(webhookRequest.getReferenceCode() != null
                ? webhookRequest.getReferenceCode()
                : (webhookRequest.getId() != null ? "SEPAY_" + webhookRequest.getId() : null));
        payment.setPaidAt(LocalDateTime.now());
        payment = paymentRepository.saveAndFlush(payment);

        Long walletId = payment.getWallet() != null ? payment.getWallet().getId() : ensureWalletId(payment.getUser());
        LocalDateTime now = LocalDateTime.now();
        walletRepository.atomicCreditBalance(walletId, payment.getCredits(), now);
        BigDecimal newBalance = walletRepository.findBalanceById(walletId).orElse(BigDecimal.ZERO);

        String gatewayLabel = StringUtils.hasText(webhookRequest.getGateway())
                ? webhookRequest.getGateway() : "SePay VietQR";
        WalletTransaction tx = WalletTransaction.builder()
                .wallet(walletRepository.getReferenceById(walletId))
                .transactionType("DEPOSIT")
                .amount(payment.getCredits())
                .balanceAfter(newBalance)
                .referenceType("PAYMENT")
                .referenceId(payment.getPaymentId())
                .description("Nạp tiền tự động qua SePay (" + gatewayLabel + "): " + payment.getTransferContent())
                .build();
        walletTransactionRepository.save(tx);

        // Send exactly once after the payment transition, wallet credit, and ledger entry succeed.
        // EmailService handles provider failures so a Resend outage cannot roll back the payment.
        emailService.sendPaymentConfirmationEmail(
                payment.getUser().getEmail(),
                payment.getUser().getFullName(),
                payment.getAmountVnd(),
                payment.getCredits(),
                payment.getPaymentId(),
                payment.getTransferContent(),
                payment.getPaidAt(),
                newBalance);

        log.info("SePay payment {} credited successfully: userId={}, credits={}, newBalance={}, sepayId={}",
                payment.getPaymentId(), payment.getUser().getId(), payment.getCredits(), newBalance, webhookRequest.getId());

        return mapToPaymentResponse(payment);
    }

    public static String buildSepayQrUrl(String bankCode, String accountNumber, BigDecimal amountVnd, String transferContent) {
        String cleanAcc = accountNumber != null ? accountNumber.replace(" ", "") : "";
        String bank = bankCode != null ? bankCode.trim() : "MBBank";
        String amt = amountVnd != null ? amountVnd.setScale(0, RoundingMode.HALF_UP).toBigInteger().toString() : "0";
        String des = transferContent != null ? transferContent : "";
        return String.format(
                "https://qr.sepay.vn/img?acc=%s&bank=%s&amount=%s&des=%s&template=compact",
                URLEncoder.encode(cleanAcc, StandardCharsets.UTF_8),
                URLEncoder.encode(bank, StandardCharsets.UTF_8),
                amt,
                URLEncoder.encode(des, StandardCharsets.UTF_8)
        );
    }

    /**
     * Extract LeoNix transfer code (e.g., LN12X7K9A2B or legacy LN12X1234) even when wrapped
     * inside noisy Vietnamese bank / MoMo transfer memos.
     */
    public String extractTransferCode(String content) {
        if (!StringUtils.hasText(content)) {
            return null;
        }
        Matcher m = TRANSFER_CODE_PATTERN.matcher(content.trim());
        if (m.find()) {
            return m.group(1).toUpperCase(Locale.ROOT).replace("_", "");
        }
        return null;
    }

    private String generateUniqueTransferCode(Long userId) {
        for (int attempt = 0; attempt < 8; attempt++) {
            StringBuilder suffix = new StringBuilder(6);
            for (int i = 0; i < 6; i++) {
                suffix.append(CODE_CHARS.charAt(SECURE_RANDOM.nextInt(CODE_CHARS.length())));
            }
            String candidate = "LN" + userId + "X" + suffix;
            if (paymentRepository.findByTransferContentIgnoreCase(candidate).isEmpty()) {
                return candidate;
            }
        }
        return "LN" + userId + "X" + UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
    }

    private void expireIfStale(Payment payment) {
        if ("PENDING".equals(payment.getStatus())
                && payment.getExpiredAt() != null
                && LocalDateTime.now().isAfter(payment.getExpiredAt())) {
            payment.setStatus("EXPIRED");
            paymentRepository.save(payment);
        }
    }

    private Long ensureWalletId(User user) {
        return walletRepository.findIdByUserId(user.getId())
                .orElseGet(() -> getOrCreateWallet(user).getId());
    }

    @Override
    @Transactional
    public void reserveCredits(User user, BigDecimal amount, String jobUuid) {
        BigDecimal safeAmount = amount != null ? amount : BigDecimal.ZERO;
        Long walletId = ensureWalletId(user);
        int updated = walletRepository.atomicReserve(user.getId(), safeAmount, LocalDateTime.now());
        if (updated == 0) {
            BigDecimal available = walletRepository.findAvailableByUserId(user.getId()).orElse(BigDecimal.ZERO);
            throw new IllegalStateException("Số dư khả dụng không đủ để thực hiện (" +
                    available + " < " + safeAmount + " credits)");
        }

        BigDecimal currentBalance = walletRepository.findBalanceById(walletId).orElse(BigDecimal.ZERO);
        WalletTransaction tx = WalletTransaction.builder()
                .wallet(walletRepository.getReferenceById(walletId))
                .transactionType("JOB_RESERVE")
                .amount(safeAmount.negate())
                .balanceAfter(currentBalance)
                .referenceType("AI_JOB")
                .referenceId(jobUuid)
                .description("Tạm khóa credit cho tác vụ " + jobUuid)
                .build();
        walletTransactionRepository.save(tx);
        log.info("Reserved {} credits for user {} on job {}", safeAmount, user.getEmail(), jobUuid);
    }

    @Override
    @Transactional
    public void settleCredits(User user, BigDecimal amount, String jobUuid) {
        BigDecimal safeAmount = amount != null ? amount : BigDecimal.ZERO;
        Long walletId = ensureWalletId(user);
        if (walletTransactionRepository.existsByWalletIdAndTransactionTypeAndReferenceTypeAndReferenceId(
                walletId, "JOB_SETTLE", "AI_JOB", jobUuid)) {
            return;
        }
        walletRepository.atomicSettle(user.getId(), safeAmount, LocalDateTime.now());
        BigDecimal newBalance = walletRepository.findBalanceById(walletId).orElse(BigDecimal.ZERO);

        WalletTransaction tx = WalletTransaction.builder()
                .wallet(walletRepository.getReferenceById(walletId))
                .transactionType("JOB_SETTLE")
                .amount(safeAmount.negate())
                .balanceAfter(newBalance)
                .referenceType("AI_JOB")
                .referenceId(jobUuid)
                .description("Khấu trừ credit hoàn thành tác vụ " + jobUuid)
                .build();
        walletTransactionRepository.save(tx);
        log.info("Settled {} credits for user {} on job {}", safeAmount, user.getEmail(), jobUuid);
    }

    @Override
    @Transactional
    public void refundCredits(User user, BigDecimal amount, String jobUuid) {
        BigDecimal safeAmount = amount != null ? amount : BigDecimal.ZERO;
        Long walletId = ensureWalletId(user);
        if (walletTransactionRepository.existsByWalletIdAndTransactionTypeAndReferenceTypeAndReferenceId(
                walletId, "JOB_REFUND", "AI_JOB", jobUuid)) {
            return;
        }
        walletRepository.atomicRefund(user.getId(), safeAmount, LocalDateTime.now());
        BigDecimal currentBalance = walletRepository.findBalanceById(walletId).orElse(BigDecimal.ZERO);

        WalletTransaction tx = WalletTransaction.builder()
                .wallet(walletRepository.getReferenceById(walletId))
                .transactionType("JOB_REFUND")
                .amount(safeAmount)
                .balanceAfter(currentBalance)
                .referenceType("AI_JOB")
                .referenceId(jobUuid)
                .description("Hoàn lại credit do tác vụ " + jobUuid + " thất bại")
                .build();
        walletTransactionRepository.save(tx);
        log.info("Refunded reserved {} credits for user {} on job {}", safeAmount, user.getEmail(), jobUuid);
    }

    @Override
    @Transactional
    public List<TransactionResponse> listTransactions(User user, Pageable pageable) {
        Wallet wallet = getOrCreateWallet(user);
        return walletTransactionRepository.findByWalletIdOrderByCreatedAtDesc(wallet.getId(), pageable)
                .stream()
                .map(tx -> TransactionResponse.builder()
                        .id(tx.getId())
                        .transactionType(tx.getTransactionType())
                        .amount(tx.getAmount())
                        .balanceAfter(tx.getBalanceAfter())
                        .referenceType(tx.getReferenceType())
                        .referenceId(tx.getReferenceId())
                        .description(tx.getDescription())
                        .createdAt(tx.getCreatedAt())
                        .build())
                .collect(Collectors.toList());
    }

    private PaymentResponse mapToPaymentResponse(Payment payment) {
        return PaymentResponse.builder()
                .paymentId(payment.getPaymentId())
                .amountVnd(payment.getAmountVnd())
                .credits(payment.getCredits())
                .paymentMethod(payment.getPaymentMethod())
                .transferContent(payment.getTransferContent())
                .bankCode(payment.getBankCode())
                .accountNumber(payment.getAccountNumber())
                .accountName(payment.getAccountName())
                .qrUrl(payment.getQrUrl())
                .status(payment.getStatus())
                .sepayId(payment.getSepayId())
                .gateway(payment.getGateway())
                .referenceCode(payment.getReferenceCode())
                .transactionDate(payment.getTransactionDate())
                .gatewayTransactionId(payment.getGatewayTransactionId())
                .description(payment.getDescription())
                .paidAt(payment.getPaidAt())
                .expiredAt(payment.getExpiredAt())
                .createdAt(payment.getCreatedAt())
                .serverTime(LocalDateTime.now())
                .build();
    }
}
