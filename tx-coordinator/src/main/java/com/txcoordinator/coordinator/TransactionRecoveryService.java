package com.txcoordinator.coordinator;

import com.txcoordinator.common.config.TxCoordinatorProperties;
import com.txcoordinator.common.enums.ParticipantStatus;
import com.txcoordinator.common.enums.TransactionStatus;
import com.txcoordinator.common.enums.TransactionType;
import com.txcoordinator.saga.SagaTransactionManager;
import com.txcoordinator.store.entity.ParticipantLog;
import com.txcoordinator.store.entity.TransactionLog;
import com.txcoordinator.store.service.TransactionStoreService;
import com.txcoordinator.tcc.TccTransactionManager;
import com.txcoordinator.xa.XaTransactionManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Slf4j
@Service
@RequiredArgsConstructor
public class TransactionRecoveryService {

    private final TransactionStoreService storeService;
    private final TxCoordinatorProperties properties;
    private final TccTransactionManager tccTransactionManager;
    private final SagaTransactionManager sagaTransactionManager;
    private final XaTransactionManager xaTransactionManager;

    private final ExecutorService recoveryExecutor = Executors.newFixedThreadPool(10);

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        if (properties.getRecovery().isEnabled() && properties.getRecovery().isStartupRecovery()) {
            log.info("Starting transaction recovery on service startup...");
            recoveryExecutor.submit(this::recoverUnfinishedTransactions);
        }
    }

    @Scheduled(fixedDelayString = "${tx.coordinator.recovery.recovery-interval-seconds:60000}")
    public void scheduledRecovery() {
        if (properties.getRecovery().isEnabled()) {
            recoveryExecutor.submit(this::processRetryQueue);
        }
    }

    @Scheduled(fixedDelayString = "${tx.coordinator.timeout.check-interval-seconds:10000}")
    public void checkTimeoutTransactions() {
        if (properties.getTimeout().isAutoRollback()) {
            recoveryExecutor.submit(this::processTimeoutTransactions);
        }
    }

    @Async
    public void recoverUnfinishedTransactions() {
        log.info("Starting recovery of unfinished transactions...");
        try {
            List<TransactionLog> unfinished = storeService.findUnfinishedTransactions();
            log.info("Found {} unfinished transactions to recover", unfinished.size());

            for (TransactionLog tx : unfinished) {
                if (tx.getRetryCount() >= properties.getRecovery().getMaxRecoveryCount()) {
                    log.warn("Transaction {} exceeds max recovery count, skipping", tx.getTxId());
                    continue;
                }
                recoverTransaction(tx);
            }
            log.info("Transaction recovery completed");
        } catch (Exception e) {
            log.error("Error during transaction recovery", e);
        }
    }

    private void recoverTransaction(TransactionLog txLog) {
        String txId = txLog.getTxId();
        Integer beforeStatus = txLog.getStatus();

        try {
            storeService.incrementTransactionRetry(txId);
            storeService.recordRecovery(txId, 1, beforeStatus, null, "Service startup recovery");

            TransactionType type = TransactionType.of(txLog.getTransactionType());
            TransactionStatus status = TransactionStatus.of(txLog.getStatus());
            List<ParticipantLog> participants = storeService.getParticipants(txId);

            switch (type) {
                case TCC:
                    recoverTccTransaction(txId, status, participants);
                    break;
                case SAGA:
                    recoverSagaTransaction(txId, status, participants);
                    break;
                case XA:
                    recoverXaTransaction(txId, status, participants);
                    break;
            }

            TransactionLog updatedTx = storeService.getTransaction(txId);
            storeService.recordRecovery(txId, 1, beforeStatus, updatedTx.getStatus(), "Recovery successful");
            log.info("Recovered transaction {} from status {} to {}", txId, beforeStatus, updatedTx.getStatus());
        } catch (Exception e) {
            log.error("Failed to recover transaction {}", txId, e);
            storeService.updateTransactionWithError(txId, TransactionStatus.FAILED, "Recovery failed: " + e.getMessage());
            storeService.recordRecovery(txId, 1, beforeStatus, TransactionStatus.FAILED.getCode(), "Recovery failed: " + e.getMessage());
        }
    }

    private void recoverTccTransaction(String txId, TransactionStatus status, List<ParticipantLog> participants) {
        switch (status) {
            case TRYING:
                tccTransactionManager.rollback(txId);
                break;
            case CONFIRMING:
                participants.stream()
                        .filter(p -> p.getStatus().equals(ParticipantStatus.CONFIRM_FAILED.getCode()))
                        .forEach(p -> tccTransactionManager.retryFailedConfirm(txId, p));
                boolean allConfirmed = participants.stream()
                        .allMatch(p -> p.getStatus().equals(ParticipantStatus.CONFIRM_SUCCESS.getCode()));
                if (allConfirmed) {
                    storeService.updateTransactionStatus(txId, TransactionStatus.SUCCESS);
                }
                break;
            case CANCELLING:
                participants.stream()
                        .filter(p -> p.getStatus().equals(ParticipantStatus.CANCEL_FAILED.getCode()))
                        .forEach(p -> tccTransactionManager.retryFailedCancel(txId, p));
                storeService.updateTransactionStatus(txId, TransactionStatus.FAILED);
                break;
            default:
                log.warn("Unknown TCC status for recovery: {}", status);
        }
    }

    private void recoverSagaTransaction(String txId, TransactionStatus status, List<ParticipantLog> participants) {
        switch (status) {
            case TRYING:
            case COMMITTING:
                sagaTransactionManager.rollback(txId);
                break;
            case ROLLING_BACK:
                storeService.updateTransactionStatus(txId, TransactionStatus.FAILED);
                break;
            default:
                log.warn("Unknown SAGA status for recovery: {}", status);
        }
    }

    private void recoverXaTransaction(String txId, TransactionStatus status, List<ParticipantLog> participants) {
        switch (status) {
            case TRYING:
            case COMMITTING:
            case ROLLING_BACK:
                xaTransactionManager.rollback(txId);
                break;
            default:
                log.warn("Unknown XA status for recovery: {}", status);
        }
    }

    private void processTimeoutTransactions() {
        try {
            LocalDateTime now = LocalDateTime.now();
            List<TransactionLog> timeoutTransactions = storeService.findTimeoutTransactions(now);
            log.debug("Found {} timeout transactions to process", timeoutTransactions.size());

            for (TransactionLog tx : timeoutTransactions) {
                if (tx.getStatus().equals(TransactionStatus.SUCCESS.getCode()) ||
                    tx.getStatus().equals(TransactionStatus.FAILED.getCode()) ||
                    tx.getStatus().equals(TransactionStatus.TIMEOUT.getCode())) {
                    continue;
                }
                processTimeoutTransaction(tx);
            }
        } catch (Exception e) {
            log.error("Error processing timeout transactions", e);
        }
    }

    private void processTimeoutTransaction(TransactionLog txLog) {
        String txId = txLog.getTxId();
        log.info("Processing timeout transaction: {}, current status: {}", txId, txLog.getStatus());

        try {
            storeService.updateTransactionStatus(txId, TransactionStatus.TIMEOUT);

            TransactionType type = TransactionType.of(txLog.getTransactionType());
            switch (type) {
                case TCC:
                    tccTransactionManager.rollback(txId);
                    break;
                case SAGA:
                    sagaTransactionManager.rollback(txId);
                    break;
                case XA:
                    xaTransactionManager.rollback(txId);
                    break;
            }

            log.info("Timeout transaction rolled back: {}", txId);
        } catch (Exception e) {
            log.error("Failed to rollback timeout transaction: {}", txId, e);
            storeService.updateTransactionWithError(txId, TransactionStatus.FAILED, "Timeout rollback failed: " + e.getMessage());
        }
    }

    private void processRetryQueue() {
        try {
            LocalDateTime now = LocalDateTime.now();
            List<ParticipantLog> pendingParticipants = storeService.findPendingRetryParticipants(now);
            log.debug("Found {} participants pending retry", pendingParticipants.size());

            for (ParticipantLog participant : pendingParticipants) {
                if (participant.getRetryCount() >= properties.getRetry().getMaxRetryCount()) {
                    log.warn("Participant {} exceeds max retry count, marking as failed", participant.getId());
                    markParticipantFailed(participant);
                    continue;
                }
                retryParticipant(participant);
            }
        } catch (Exception e) {
            log.error("Error processing retry queue", e);
        }
    }

    private void retryParticipant(ParticipantLog participant) {
        String txId = participant.getTxId();
        TransactionLog txLog = storeService.getTransaction(txId);
        if (txLog == null) {
            log.warn("Transaction not found for participant retry: {}", txId);
            return;
        }

        TransactionType type = TransactionType.of(txLog.getTransactionType());
        Integer status = participant.getStatus();

        try {
            if (type == TransactionType.TCC) {
                if (status.equals(ParticipantStatus.CONFIRM_FAILED.getCode())) {
                    tccTransactionManager.retryFailedConfirm(txId, participant);
                } else if (status.equals(ParticipantStatus.CANCEL_FAILED.getCode())) {
                    tccTransactionManager.retryFailedCancel(txId, participant);
                }
            }

            updateTransactionFinalStatus(txId);
        } catch (Exception e) {
            log.error("Retry failed for participant: {}", participant.getId(), e);
            storeService.updateParticipantNextRetryTime(participant.getId(),
                    LocalDateTime.now().plusSeconds(calculateNextRetryDelay(participant.getRetryCount())));
        }
    }

    private long calculateNextRetryDelay(int retryCount) {
        long baseDelay = properties.getRetry().getRetryIntervalSeconds();
        long delay = baseDelay;
        for (int i = 0; i < retryCount; i++) {
            delay = Math.min(delay * properties.getRetry().getRetryBackoffMultiplier(),
                    properties.getRetry().getMaxRetryIntervalSeconds());
        }
        return delay;
    }

    private void markParticipantFailed(ParticipantLog participant) {
        storeService.updateParticipantStatus(participant.getId(),
                ParticipantStatus.FAILED.getCode(), null, "Max retry count exceeded");
        updateTransactionFinalStatus(participant.getTxId());
    }

    private void updateTransactionFinalStatus(String txId) {
        List<ParticipantLog> participants = storeService.getParticipants(txId);
        boolean allSuccess = participants.stream()
                .allMatch(p -> p.getStatus().equals(ParticipantStatus.CONFIRM_SUCCESS.getCode()) ||
                        p.getStatus().equals(ParticipantStatus.CANCEL_SUCCESS.getCode()) ||
                        p.getStatus().equals(ParticipantStatus.TRY_SUCCESS.getCode()));
        boolean anyFailed = participants.stream()
                .anyMatch(p -> p.getStatus().equals(ParticipantStatus.CONFIRM_FAILED.getCode()) ||
                        p.getStatus().equals(ParticipantStatus.CANCEL_FAILED.getCode()) ||
                        p.getStatus().equals(ParticipantStatus.FAILED.getCode()));

        if (allSuccess) {
            TransactionLog txLog = storeService.getTransaction(txId);
            if (txLog.getStatus().equals(TransactionStatus.CONFIRMING.getCode())) {
                storeService.updateTransactionStatus(txId, TransactionStatus.SUCCESS);
            } else if (txLog.getStatus().equals(TransactionStatus.CANCELLING.getCode())) {
                storeService.updateTransactionStatus(txId, TransactionStatus.FAILED);
            }
        } else if (!anyFailed) {
        }
    }
}
