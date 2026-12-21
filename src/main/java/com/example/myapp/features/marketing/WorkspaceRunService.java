package com.example.myapp.features.marketing;

import com.example.myapp.exception.PublicErrorMessages;
import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.auth.UserRepository;
import com.example.myapp.features.marketing.dto.WorkspaceRunDto;
import com.example.myapp.features.requestaudit.RequestAuditService;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

@Service
@RequiredArgsConstructor
@Slf4j
public class WorkspaceRunService {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private static final List<String> ACTIVE_STATUSES = List.of("RUNNING", "QUEUED");
    private static final long STALE_RUN_TIMEOUT_MINUTES = 30L;

    private final WorkspaceRunRepository runRepository;
    private final UserRepository userRepository;
    private final WalletService walletService;
    private final RequestAuditService requestAuditService;
    private final PlatformTransactionManager transactionManager;

    private final ExecutorService executor = Executors.newFixedThreadPool(8);
    private final Map<String, Future<?>> activeFutures = new ConcurrentHashMap<>();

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

    @EventListener(ApplicationReadyEvent.class)
    public void recoverOrphanedRunsOnStartup() {
        List<WorkspaceRun> orphans = runRepository.findByStatusIn(ACTIVE_STATUSES);
        if (orphans.isEmpty()) {
            return;
        }
        log.warn("Recovering {} orphaned workspace run(s) left RUNNING/QUEUED before startup", orphans.size());
        for (WorkspaceRun orphan : orphans) {
            failAndRefundIfActive(
                    orphan.getRunUuid(),
                    "Tác vụ bị gián đoạn khi máy chủ khởi động lại — đã hoàn tiền tự động.",
                    "FAILED",
                    "failed"
            );
        }
    }

    @Scheduled(fixedDelay = 30_000L)
    public void cleanupStaleRuns() {
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(STALE_RUN_TIMEOUT_MINUTES);
        List<WorkspaceRun> stale = runRepository.findByStatusInAndUpdatedAtBefore(ACTIVE_STATUSES, cutoff);
        for (WorkspaceRun run : stale) {
            log.warn("Timing out stale workspace run {} (updatedAt={})", run.getRunUuid(), run.getUpdatedAt());
            Future<?> fut = activeFutures.remove(run.getRunUuid());
            if (fut != null) {
                fut.cancel(true);
            }
            failAndRefundIfActive(
                    run.getRunUuid(),
                    "Quá thời gian xử lý (" + STALE_RUN_TIMEOUT_MINUTES + " phút) — đã tự động hủy và hoàn tiền.",
                    "FAILED",
                    "failed"
            );
        }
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
        Future<?> future = executor.submit(() -> executeBackgroundRun(runUuid, userId, safeCost, task));
        activeFutures.put(runUuid, future);
        return getRun(user, created.getRunUuid());
    }

    public WorkspaceRunDto getRun(User user, String runUuid) {
        WorkspaceRun run = runRepository.findByRunUuidAndUserId(runUuid, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("WorkspaceRun", "runUuid", runUuid));

        if (isActiveStatus(run.getStatus()) && isStale(run)) {
            Future<?> fut = activeFutures.remove(runUuid);
            if (fut != null) {
                fut.cancel(true);
            }
            failAndRefundIfActive(
                    runUuid,
                    "Quá thời gian xử lý (" + STALE_RUN_TIMEOUT_MINUTES + " phút) — đã tự động hủy và hoàn tiền.",
                    "FAILED",
                    "failed"
            );
            run = runRepository.findByRunUuidAndUserId(runUuid, user.getId()).orElse(run);
        }

        Wallet wallet = walletService.getOrCreateWallet(user);
        return toDto(run, wallet.getAvailable());
    }

    public WorkspaceRunDto cancelRunByUser(User user, String runUuid) {
        WorkspaceRun run = runRepository.findByRunUuidAndUserId(runUuid, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("WorkspaceRun", "runUuid", runUuid));
        if (isActiveStatus(run.getStatus())) {
            Future<?> fut = activeFutures.remove(runUuid);
            if (fut != null) {
                fut.cancel(true);
            }
            failAndRefundIfActive(
                    runUuid,
                    "Người dùng đã hủy tác vụ — đã hoàn tiền tự động.",
                    "CANCELLED",
                    "cancelled"
            );
        }
        WorkspaceRun refreshed = runRepository.findByRunUuidAndUserId(runUuid, user.getId()).orElse(run);
        Wallet wallet = walletService.getOrCreateWallet(user);
        return toDto(refreshed, wallet.getAvailable());
    }

    public WorkspaceRunDto cancelRunByAdmin(String runUuid) {
        WorkspaceRun run = runRepository.findByRunUuid(runUuid)
                .orElseThrow(() -> new ResourceNotFoundException("WorkspaceRun", "runUuid", runUuid));
        if (isActiveStatus(run.getStatus())) {
            Future<?> fut = activeFutures.remove(runUuid);
            if (fut != null) {
                fut.cancel(true);
            }
            failAndRefundIfActive(
                    runUuid,
                    "Quản trị viên đã hủy tác vụ — đã hoàn tiền tự động.",
                    "CANCELLED",
                    "cancelled"
            );
        }
        WorkspaceRun refreshed = runRepository.findByRunUuid(runUuid).orElse(run);
        return toDto(refreshed, null);
    }

    public List<WorkspaceRunDto> listQueue(User user, int limit) {
        int safeLimit = Math.max(1, Math.min(50, limit));
        Wallet wallet = walletService.getOrCreateWallet(user);
        return runRepository.findByUserIdOrderByCreatedAtDesc(user.getId(), PageRequest.of(0, safeLimit))
                .stream()
                .map(run -> toDto(run, wallet.getAvailable()))
                .toList();
    }

    public List<WorkspaceRunDto> listQueueByKinds(User user, Collection<String> kinds, int limit) {
        int safeLimit = Math.max(1, Math.min(50, limit));
        List<WorkspaceRun> rows = runRepository.findByUserIdAndKindInOrderByCreatedAtDesc(
                user.getId(), kinds, PageRequest.of(0, safeLimit));
        boolean refreshed = false;
        for (WorkspaceRun r : rows) {
            if (isActiveStatus(r.getStatus()) && isStale(r)) {
                Future<?> fut = activeFutures.remove(r.getRunUuid());
                if (fut != null) {
                    fut.cancel(true);
                }
                failAndRefundIfActive(
                        r.getRunUuid(),
                        "Quá thời gian xử lý (" + STALE_RUN_TIMEOUT_MINUTES + " phút) — đã tự động hủy và hoàn tiền.",
                        "FAILED",
                        "failed"
                );
                refreshed = true;
            }
        }
        if (refreshed) {
            rows = runRepository.findByUserIdAndKindInOrderByCreatedAtDesc(
                    user.getId(), kinds, PageRequest.of(0, safeLimit));
        }
        Wallet wallet = walletService.getOrCreateWallet(user);
        return rows.stream()
                .map(run -> toDto(run, wallet.getAvailable()))
                .toList();
    }

    public Page<WorkspaceRun> searchAdminRuns(
            String query,
            String kind,
            Collection<String> allowedKinds,
            String status,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = (size > 0 && size <= 100) ? size : 30;
        boolean kindsEmpty = allowedKinds == null || allowedKinds.isEmpty();
        Collection<String> safeKinds = kindsEmpty ? List.of("__NONE__") : allowedKinds;
        return runRepository.searchAdminRuns(
                query != null ? query.trim() : null,
                kind != null ? kind.trim() : null,
                safeKinds,
                kindsEmpty,
                status != null ? status.trim() : null,
                PageRequest.of(safePage, safeSize)
        );
    }

    public long countByKinds(Collection<String> kinds) {
        return runRepository.countByKindIn(kinds);
    }

    public long countByKindsAndStatus(Collection<String> kinds, String status) {
        return runRepository.countByKindInAndStatus(kinds, status);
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
                .errorMessage("FAILED".equalsIgnoreCase(run.getStatus())
                        ? PublicErrorMessages.safeExceptionMessage(
                                run.getErrorMessage(),
                                PublicErrorMessages.GENERATION_FAILED
                        )
                        : null)
                .availableBalance(availableBalance)
                .createdAt(run.getCreatedAt())
                .finishedAt(run.getFinishedAt())
                .build();
    }

    void executeBackgroundRun(String runUuid, Long userId, BigDecimal cost, RunTask task) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        RunProgressUpdater updater = (stage, partialStream) -> tx.executeWithoutResult(s ->
                runRepository.findByRunUuidAndUserId(runUuid, userId).ifPresent(r -> {
                    if (!isActiveStatus(r.getStatus())) {
                        return;
                    }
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
            String resultJson = toJsonStrict(resultObj);

            tx.executeWithoutResult(s -> {
                User owner = userRepository.findById(userId).orElse(null);
                if (owner == null) {
                    return;
                }
                int updated = runRepository.transitionActiveRun(
                        runUuid,
                        "DONE",
                        "saving",
                        resultJson,
                        null,
                        false,
                        LocalDateTime.now()
                );
                if (updated == 1 && cost.compareTo(BigDecimal.ZERO) > 0) {
                    walletService.settleCredits(owner, cost, runUuid);
                }
            });
        } catch (Throwable ex) {
            log.warn("Workspace run {} failed: {}", runUuid, ex.getMessage());
            String errMsg = ex.getMessage() != null && !ex.getMessage().isBlank()
                    ? ex.getMessage()
                    : ex.getClass().getSimpleName();
            failAndRefundIfActive(runUuid, errMsg, "FAILED", "failed");
            if (ex instanceof Error err && !(ex instanceof AssertionError)) {
                throw err;
            }
        } finally {
            activeFutures.remove(runUuid);
        }
    }

    void failAndRefundIfActive(String runUuid, String errorMessage, String targetStatus, String targetStage) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(s -> {
            WorkspaceRun run = runRepository.findByRunUuid(runUuid).orElse(null);
            if (run == null || !isActiveStatus(run.getStatus())) {
                return;
            }
            BigDecimal cost = run.getCostCredits() != null ? run.getCostCredits() : BigDecimal.ZERO;
            User owner = run.getUser() != null ? userRepository.findById(run.getUser().getId()).orElse(null) : null;
            boolean shouldRefund = owner != null
                    && cost.compareTo(BigDecimal.ZERO) > 0
                    && !Boolean.TRUE.equals(run.getRefunded());

            int updated = runRepository.transitionActiveRun(
                    runUuid,
                    targetStatus,
                    targetStage,
                    null,
                    errorMessage,
                    shouldRefund,
                    LocalDateTime.now()
            );
            if (updated == 1 && shouldRefund) {
                walletService.refundCredits(owner, cost, runUuid);
            }
        });
    }

    private static boolean isActiveStatus(String status) {
        return "RUNNING".equalsIgnoreCase(status) || "QUEUED".equalsIgnoreCase(status);
    }

    private static boolean isStale(WorkspaceRun run) {
        LocalDateTime ref = run.getUpdatedAt() != null ? run.getUpdatedAt() : run.getCreatedAt();
        return ref != null && ref.isBefore(LocalDateTime.now().minusMinutes(STALE_RUN_TIMEOUT_MINUTES));
    }

    private static String toJson(Object obj) {
        if (obj == null) return null;
        if (obj instanceof String s) return s;
        try {
            return MAPPER.writeValueAsString(obj);
        } catch (Exception ex) {
            log.warn("Failed serializing run payload {}: {}", obj.getClass().getSimpleName(), ex.getMessage());
            return null;
        }
    }

    private static String toJsonStrict(Object obj) {
        if (obj == null) return null;
        if (obj instanceof String s) return s;
        try {
            return MAPPER.writeValueAsString(obj);
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể tuần tự hóa kết quả tác vụ (" + obj.getClass().getSimpleName() + "): " + ex.getMessage(), ex);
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
