package com.example.myapp.features.marketing;

import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.auth.UserRepository;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.features.requestaudit.RequestAuditService;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Service
@RequiredArgsConstructor
@Slf4j
public class WorkspaceRunService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final WorkspaceRunRepository runRepository;
    private final UserRepository userRepository;
    private final WalletService walletService;
    private final RequestAuditService requestAuditService;
    private final PlatformTransactionManager transactionManager;

    private final ExecutorService executor = Executors.newFixedThreadPool(4);

    @FunctionalInterface
    public interface RunTask {
        Object execute(RunProgressUpdater progress) throws Exception;
    }

    public interface RunProgressUpdater {
        void updateStage(String stage, String partialStreamText);
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    public WorkspaceRunDto startAsyncRun(
            User user,
            String kind,
            String runUuidPrefix,
            BigDecimal costCredits,
            Object inputPayload,
            RunTask task
    ) {
        BigDecimal safeCost = costCredits != null && costCredits.compareTo(BigDecimal.ZERO) > 0
                ? costCredits
                : BigDecimal.ZERO;
        String runUuid = runUuidPrefix + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        WorkspaceRun created = tx.execute(status -> {
            if (safeCost.compareTo(BigDecimal.ZERO) > 0) {
                try {
                    walletService.reserveCredits(user, safeCost, runUuid);
                } catch (RuntimeException ex) {
                    requestAuditService.recordError(
                            runUuid,
                            user.getEmail(),
                            kind,
                            kind.toUpperCase(),
                            "RESERVATION",
                            ex.getMessage()
                    );
                    throw new IllegalArgumentException(ex.getMessage(), ex);
                }
            }
            WorkspaceRun entity = WorkspaceRun.builder()
                    .runUuid(runUuid)
                    .user(user)
                    .kind(kind)
                    .status("RUNNING")
                    .stage("writing")
                    .inputJson(toJson(inputPayload))
                    .costCredits(safeCost)
                    .refunded(false)
                    .build();
            return runRepository.save(entity);
        });

        Long userId = user.getId();
        executor.submit(() -> executeBackgroundRun(runUuid, userId, safeCost, task));
        return getRun(user, created.getRunUuid());
    }

    public WorkspaceRunDto getRun(User user, String runUuid) {
        WorkspaceRun run = runRepository.findByRunUuidAndUserId(runUuid, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("WorkspaceRun", "runUuid", runUuid));
        Wallet wallet = walletService.getOrCreateWallet(user);
        return toDto(run, wallet.getAvailable());
    }

    public List<WorkspaceRunDto> listQueue(User user, int limit) {
        int safeLimit = Math.max(1, Math.min(50, limit));
        Wallet wallet = walletService.getOrCreateWallet(user);
        return runRepository.findByUserIdOrderByCreatedAtDesc(user.getId(), PageRequest.of(0, safeLimit))
                .stream()
                .map(run -> toDto(run, wallet.getAvailable()))
                .toList();
    }

    private WorkspaceRunDto toDto(WorkspaceRun run, BigDecimal availableBalance) {
        return WorkspaceRunDto.builder()
                .runUuid(run.getRunUuid())
                .kind(run.getKind())
                .status(run.getStatus())
                .stage(run.getStage())
                .streamText(run.getStreamText())
                .result(fromJson(run.getResultJson()))
                .costCredits(run.getCostCredits())
                .refunded(run.getRefunded())
                .errorMessage(run.getErrorMessage())
                .availableBalance(availableBalance)
                .createdAt(run.getCreatedAt())
                .finishedAt(run.getFinishedAt())
                .build();
    }

    private void executeBackgroundRun(String runUuid, Long userId, BigDecimal cost, RunTask task) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        RunProgressUpdater updater = (stage, partialStream) -> tx.executeWithoutResult(s ->
                runRepository.findByRunUuidAndUserId(runUuid, userId).ifPresent(r -> {
                    if (stage != null && !stage.isBlank()) {
                        r.setStage(stage);
                    }
                    if (partialStream != null) {
                        r.setStreamText(partialStream);
                    }
                    runRepository.save(r);
                })
        );

        try {
            Object resultObj = task.execute(updater);
            String resultJson = toJson(resultObj);

            tx.executeWithoutResult(s -> {
                WorkspaceRun run = runRepository.findByRunUuidAndUserId(runUuid, userId).orElse(null);
                User owner = userRepository.findById(userId).orElse(null);
                if (run == null || owner == null) {
                    return;
                }
                if (cost.compareTo(BigDecimal.ZERO) > 0) {
                    walletService.settleCredits(owner, cost, runUuid);
                }
                run.setStatus("DONE");
                run.setStage("saving");
                run.setResultJson(resultJson);
                run.setFinishedAt(LocalDateTime.now());
                runRepository.save(run);
            });
        } catch (Exception ex) {
            log.warn("Workspace run {} failed: {}", runUuid, ex.getMessage());
            tx.executeWithoutResult(s -> {
                WorkspaceRun run = runRepository.findByRunUuidAndUserId(runUuid, userId).orElse(null);
                User owner = userRepository.findById(userId).orElse(null);
                boolean didRefund = false;
                if (owner != null && cost.compareTo(BigDecimal.ZERO) > 0) {
                    walletService.refundCredits(owner, cost, runUuid);
                    didRefund = true;
                }
                if (run != null) {
                    run.setStatus("FAILED");
                    run.setStage("failed");
                    run.setRefunded(didRefund);
                    run.setErrorMessage(ex.getMessage());
                    run.setFinishedAt(LocalDateTime.now());
                    runRepository.save(run);
                }
            });
        }
    }

    private static String toJson(Object obj) {
        if (obj == null) return null;
        if (obj instanceof String s) return s;
        try {
            return MAPPER.writeValueAsString(obj);
        } catch (Exception ex) {
            return null;
        }
    }

    private static Object fromJson(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return MAPPER.readValue(json, Object.class);
        } catch (Exception ex) {
            return json;
        }
    }
}
