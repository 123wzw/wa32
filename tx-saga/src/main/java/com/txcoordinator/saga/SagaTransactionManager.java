package com.txcoordinator.saga;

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
import java.util.Collections;
import java.util.List;

@Service
public class SagaTransactionManager extends AbstractTransactionManager {
    public SagaTransactionManager(TransactionStoreService storeService, TxCoordinatorProperties properties) {
        super(storeService, properties);
    }

    @Override
    public TransactionType getTransactionType() {
        return TransactionType.SAGA;
    }

    @Override
    protected TransactionResponse doProcessTransaction(String txId, TransactionLog transactionLog, List<ParticipantLog> participants) {
        try {
            storeService.updateTransactionStatus(txId, TransactionStatus.COMMITTING);

            List<ParticipantLog> executedParticipants = new ArrayList<>();
            boolean allSuccess = true;

            for (ParticipantLog participant : participants) {
                try {
                    String response = callParticipant(participant.getCommitUrl(), txId, participant.getRequestData());
                    storeService.updateParticipantStatus(participant.getId(), ParticipantStatus.COMMIT_SUCCESS.getCode(), response, null);
                    executedParticipants.add(participant);
                    log.info("SAGA Commit success: txId={}, service={}", txId, participant.getServiceName());
                } catch (Exception e) {
                    allSuccess = false;
                    storeService.updateParticipantStatus(participant.getId(), ParticipantStatus.COMMIT_FAILED.getCode(), null, e.getMessage());
                    log.error("SAGA Commit failed: txId={}, service={}", txId, participant.getServiceName(), e);
                    doCompensate(txId, executedParticipants);
                    break;
                }
            }

            storeService.updateTransactionStatus(txId, allSuccess ? TransactionStatus.SUCCESS : TransactionStatus.FAILED);
            return getTransaction(txId);
        } catch (Exception e) {
            log.error("SAGA transaction error: txId={}", txId, e);
            storeService.updateTransactionWithError(txId, TransactionStatus.FAILED, e.getMessage());
            throw new TxException("SAGA transaction failed: " + e.getMessage(), e);
        }
    }

    private void doCompensate(String txId, List<ParticipantLog> participants) {
        storeService.updateTransactionStatus(txId, TransactionStatus.ROLLING_BACK);
        Collections.reverse(participants);

        for (ParticipantLog participant : participants) {
            try {
                String response = callParticipant(participant.getCompensateUrl(), txId, participant.getRequestData());
                storeService.updateParticipantStatus(participant.getId(), ParticipantStatus.ROLLBACK_SUCCESS.getCode(), response, null);
                log.info("SAGA Compensate success: txId={}, service={}", txId, participant.getServiceName());
            } catch (Exception e) {
                storeService.updateParticipantStatus(participant.getId(), ParticipantStatus.ROLLBACK_FAILED.getCode(), null, e.getMessage());
                log.error("SAGA Compensate failed: txId={}, service={}", txId, participant.getServiceName(), e);
            }
        }
    }

    @Override
    public void commit(String txId) {
        TransactionLog log = storeService.getTransaction(txId);
        if (log == null) {
            throw new TxException("Transaction not found: " + txId);
        }
        List<ParticipantLog> participants = storeService.getParticipants(txId);
        doProcessTransaction(txId, log, participants);
    }

    @Override
    public void rollback(String txId) {
        TransactionLog log = storeService.getTransaction(txId);
        if (log == null) {
            throw new TxException("Transaction not found: " + txId);
        }
        List<ParticipantLog> participants = storeService.getParticipants(txId);
        doCompensate(txId, participants);
        storeService.updateTransactionStatus(txId, TransactionStatus.FAILED);
    }
}
