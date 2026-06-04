package com.txcoordinator.xa;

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
public class XaTransactionManager extends AbstractTransactionManager {
    public XaTransactionManager(TransactionStoreService storeService, TxCoordinatorProperties properties) {
        super(storeService, properties);
    }

    @Override
    public TransactionType getTransactionType() {
        return TransactionType.XA;
    }

    @Override
    protected TransactionResponse doProcessTransaction(String txId, TransactionLog transactionLog, List<ParticipantLog> participants) {
        try {
            storeService.updateTransactionStatus(txId, TransactionStatus.COMMITTING);

            List<ParticipantLog> preparedParticipants = new ArrayList<>();
            boolean allPrepared = true;

            for (ParticipantLog participant : participants) {
                try {
                    String response = callParticipant(participant.getCommitUrl(), txId, participant.getRequestData());
                    storeService.updateParticipantStatus(participant.getId(), ParticipantStatus.COMMIT_SUCCESS.getCode(), response, null);
                    preparedParticipants.add(participant);
                    log.info("XA Prepare success: txId={}, service={}", txId, participant.getServiceName());
                } catch (Exception e) {
                    allPrepared = false;
                    storeService.updateParticipantStatus(participant.getId(), ParticipantStatus.COMMIT_FAILED.getCode(), null, e.getMessage());
                    log.error("XA Prepare failed: txId={}, service={}", txId, participant.getServiceName(), e);
                    doRollback(txId, preparedParticipants);
                    break;
                }
            }

            if (allPrepared) {
                doCommit(txId, participants);
            }

            return getTransaction(txId);
        } catch (Exception e) {
            log.error("XA transaction error: txId={}", txId, e);
            storeService.updateTransactionWithError(txId, TransactionStatus.FAILED, e.getMessage());
            throw new TxException("XA transaction failed: " + e.getMessage(), e);
        }
    }

    private void doCommit(String txId, List<ParticipantLog> participants) {
        boolean allSuccess = true;
        for (ParticipantLog participant : participants) {
            try {
                String response = callParticipant(participant.getCommitUrl(), txId, participant.getRequestData());
                storeService.updateParticipantStatus(participant.getId(), ParticipantStatus.COMMIT_SUCCESS.getCode(), response, null);
                log.info("XA Commit success: txId={}, service={}", txId, participant.getServiceName());
            } catch (Exception e) {
                allSuccess = false;
                storeService.updateParticipantStatus(participant.getId(), ParticipantStatus.COMMIT_FAILED.getCode(), null, e.getMessage());
                log.error("XA Commit failed: txId={}, service={}", txId, participant.getServiceName(), e);
            }
        }
        storeService.updateTransactionStatus(txId, allSuccess ? TransactionStatus.SUCCESS : TransactionStatus.FAILED);
    }

    private void doRollback(String txId, List<ParticipantLog> participants) {
        storeService.updateTransactionStatus(txId, TransactionStatus.ROLLING_BACK);
        for (ParticipantLog participant : participants) {
            try {
                String response = callParticipant(participant.getRollbackUrl(), txId, participant.getRequestData());
                storeService.updateParticipantStatus(participant.getId(), ParticipantStatus.ROLLBACK_SUCCESS.getCode(), response, null);
                log.info("XA Rollback success: txId={}, service={}", txId, participant.getServiceName());
            } catch (Exception e) {
                storeService.updateParticipantStatus(participant.getId(), ParticipantStatus.ROLLBACK_FAILED.getCode(), null, e.getMessage());
                log.error("XA Rollback failed: txId={}, service={}", txId, participant.getServiceName(), e);
            }
        }
        storeService.updateTransactionStatus(txId, TransactionStatus.FAILED);
    }

    @Override
    public void commit(String txId) {
        TransactionLog log = storeService.getTransaction(txId);
        if (log == null) {
            throw new TxException("Transaction not found: " + txId);
        }
        List<ParticipantLog> participants = storeService.getParticipants(txId);
        doCommit(txId, participants);
    }

    @Override
    public void rollback(String txId) {
        TransactionLog log = storeService.getTransaction(txId);
        if (log == null) {
            throw new TxException("Transaction not found: " + txId);
        }
        List<ParticipantLog> participants = storeService.getParticipants(txId);
        doRollback(txId, participants);
    }
}
