package com.txcoordinator.tcc;

import com.txcoordinator.common.config.TxCoordinatorProperties;
import com.txcoordinator.common.dto.TransactionCreateRequest;
import com.txcoordinator.common.dto.TransactionResponse;
import com.txcoordinator.common.enums.ParticipantStatus;
import com.txcoordinator.common.enums.TransactionStatus;
import com.txcoordinator.common.enums.TransactionType;
import com.txcoordinator.common.exception.TxException;
import com.txcoordinator.manager.AbstractTransactionManager;
import com.txcoordinator.store.entity.ParticipantLog;
import com.txcoordinator.store.entity.TransactionLog;
import com.txcoordinator.store.service.TransactionStoreService;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class TccTransactionManager extends AbstractTransactionManager {

    public TccTransactionManager(TransactionStoreService storeService, TxCoordinatorProperties properties) {
        super(storeService, properties);
    }

    @Override
    public TransactionType getTransactionType() {
        return TransactionType.TCC;
    }

    @Override
    protected TransactionResponse doProcessTransaction(String txId, TransactionLog transactionLog, List<ParticipantLog> participants) {
        try {
            storeService.updateTransactionStatus(txId, TransactionStatus.TRYING);

            boolean allTrySuccess = true;
            List<ParticipantLog> successParticipants = new ArrayList<>();

            for (ParticipantLog participant : participants) {
                try {
                    String response = callParticipantWithTimeout(
                            participant.getTryUrl(), txId, participant.getRequestData(),
                            properties.getRetry().getMaxRetryCount(),
                            participant.getTimeout()
                    );
                    storeService.updateParticipantStatus(participant.getId(), ParticipantStatus.TRY_SUCCESS.getCode(), response, null);
                    successParticipants.add(participant);
                    log.info("TCC Try success: txId={}, service={}", txId, participant.getServiceName());
                } catch (Exception e) {
                    allTrySuccess = false;
                    storeService.updateParticipantStatus(participant.getId(), ParticipantStatus.TRY_FAILED.getCode(), null, e.getMessage());
                    log.error("TCC Try failed: txId={}, service={}, error={}", txId, participant.getServiceName(), e.getMessage());
                    break;
                }
            }

            if (allTrySuccess) {
                return doConfirm(txId, participants);
            } else {
                return doCancel(txId, successParticipants);
            }
        } catch (Exception e) {
            log.error("TCC transaction error: txId={}", txId, e);
            storeService.updateTransactionWithError(txId, TransactionStatus.FAILED, e.getMessage());
            throw new TxException("TCC transaction failed: " + e.getMessage(), e);
        }
    }

    private TransactionResponse doConfirm(String txId, List<ParticipantLog> participants) {
        storeService.updateTransactionStatus(txId, TransactionStatus.CONFIRMING);
        List<ParticipantLog> failedParticipants = new ArrayList<>();
        int confirmTimeout = properties.getTcc().getConfirmTimeout();

        for (ParticipantLog participant : participants) {
            boolean success = confirmParticipant(txId, participant, confirmTimeout);
            if (!success) {
                failedParticipants.add(participant);
            }
        }

        if (!failedParticipants.isEmpty()) {
            log.warn("TCC Confirm partial failed: txId={}, failedCount={}", txId, failedParticipants.size());
            scheduleAsyncRetry(txId, failedParticipants, true);
        }

        TransactionStatus finalStatus = failedParticipants.isEmpty() ? TransactionStatus.SUCCESS : TransactionStatus.CONFIRMING;
        storeService.updateTransactionStatus(txId, finalStatus);

        return getTransaction(txId);
    }

    private boolean confirmParticipant(String txId, ParticipantLog participant, int timeout) {
        try {
            int maxRetries = properties.getRetry().getMaxRetryCount();
            String response = callParticipantWithTimeout(
                    participant.getConfirmUrl(), txId, participant.getRequestData(),
                    maxRetries, timeout
            );
            storeService.updateParticipantStatus(participant.getId(), ParticipantStatus.CONFIRM_SUCCESS.getCode(), response, null);
            log.info("TCC Confirm success: txId={}, service={}", txId, participant.getServiceName());
            return true;
        } catch (Exception e) {
            storeService.updateParticipantStatus(
                    participant.getId(),
                    ParticipantStatus.CONFIRM_FAILED.getCode(),
                    null,
                    e.getMessage()
            );
            storeService.incrementParticipantRetry(participant.getId());
            log.error("TCC Confirm failed: txId={}, service={}, error={}", txId, participant.getServiceName(), e.getMessage());
            return false;
        }
    }

    private TransactionResponse doCancel(String txId, List<ParticipantLog> participants) {
        storeService.updateTransactionStatus(txId, TransactionStatus.CANCELLING);
        List<ParticipantLog> failedParticipants = new ArrayList<>();
        int cancelTimeout = properties.getTcc().getCancelTimeout();

        for (ParticipantLog participant : participants) {
            if (participant.getStatus().equals(ParticipantStatus.TRY_SUCCESS.getCode()) ||
                participant.getStatus().equals(ParticipantStatus.CONFIRM_SUCCESS.getCode())) {
                boolean success = cancelParticipant(txId, participant, cancelTimeout);
                if (!success) {
                    failedParticipants.add(participant);
                }
            }
        }

        if (!failedParticipants.isEmpty()) {
            log.warn("TCC Cancel partial failed: txId={}, failedCount={}", txId, failedParticipants.size());
            scheduleAsyncRetry(txId, failedParticipants, false);
        }

        TransactionStatus finalStatus = failedParticipants.isEmpty() ? TransactionStatus.FAILED : TransactionStatus.CANCELLING;
        storeService.updateTransactionStatus(txId, finalStatus);

        return getTransaction(txId);
    }

    private boolean cancelParticipant(String txId, ParticipantLog participant, int timeout) {
        try {
            int maxRetries = properties.getRetry().getMaxRetryCount();
            String response = callParticipantWithTimeout(
                    participant.getCancelUrl(), txId, participant.getRequestData(),
                    maxRetries, timeout
            );
            storeService.updateParticipantStatus(participant.getId(), ParticipantStatus.CANCEL_SUCCESS.getCode(), response, null);
            log.info("TCC Cancel success: txId={}, service={}", txId, participant.getServiceName());
            return true;
        } catch (Exception e) {
            storeService.updateParticipantStatus(
                    participant.getId(),
                    ParticipantStatus.CANCEL_FAILED.getCode(),
                    null,
                    e.getMessage()
            );
            storeService.incrementParticipantRetry(participant.getId());
            log.error("TCC Cancel failed: txId={}, service={}, error={}", txId, participant.getServiceName(), e.getMessage());
            return false;
        }
    }

    private void scheduleAsyncRetry(String txId, List<ParticipantLog> participants, boolean isConfirm) {
        for (ParticipantLog participant : participants) {
            LocalDateTime nextRetryTime = LocalDateTime.now().plusSeconds(properties.getRetry().getRetryIntervalSeconds());
            storeService.updateParticipantNextRetryTime(participant.getId(), nextRetryTime);
        }
        log.info("Scheduled async retry: txId={}, count={}, isConfirm={}", txId, participants.size(), isConfirm);
    }

    @Override
    public void commit(String txId) {
        TransactionLog transactionLog = storeService.getTransaction(txId);
        if (transactionLog == null) {
            throw new TxException("Transaction not found: " + txId);
        }
        if (isTransactionExpired(transactionLog)) {
            throw new TxException("Transaction expired: " + txId);
        }
        List<ParticipantLog> participants = storeService.getParticipants(txId);
        doConfirm(txId, participants);
    }

    @Override
    public void rollback(String txId) {
        TransactionLog transactionLog = storeService.getTransaction(txId);
        if (transactionLog == null) {
            throw new TxException("Transaction not found: " + txId);
        }
        List<ParticipantLog> participants = storeService.getParticipants(txId);
        doCancel(txId, participants);
    }

    public void retryFailedConfirm(String txId, ParticipantLog participant) {
        if (shouldRetry(participant)) {
            confirmParticipant(txId, participant, properties.getTcc().getConfirmTimeout());
        }
    }

    public void retryFailedCancel(String txId, ParticipantLog participant) {
        if (shouldRetry(participant)) {
            cancelParticipant(txId, participant, properties.getTcc().getCancelTimeout());
        }
    }
}
