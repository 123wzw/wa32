package com.txcoordinator.monitor.service;

import com.txcoordinator.common.dto.MonitorDTO;
import com.txcoordinator.common.enums.TransactionStatus;
import com.txcoordinator.common.enums.TransactionType;
import com.txcoordinator.common.exception.TxException;
import com.txcoordinator.coordinator.TransactionCoordinator;
import com.txcoordinator.saga.SagaTransactionManager;
import com.txcoordinator.store.entity.ParticipantLog;
import com.txcoordinator.store.entity.TransactionLog;
import com.txcoordinator.store.service.TransactionStoreService;
import com.txcoordinator.tcc.TccTransactionManager;
import com.txcoordinator.xa.XaTransactionManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ManualInterventionService {

    private final TransactionStoreService storeService;
    private final TransactionCoordinator transactionCoordinator;
    private final TccTransactionManager tccTransactionManager;
    private final SagaTransactionManager sagaTransactionManager;
    private final XaTransactionManager xaTransactionManager;

    @Transactional(rollbackFor = Exception.class)
    public MonitorDTO.ManualOperationResult manualCommit(MonitorDTO.ManualOperationRequest request) {
        String txId = request.getTxId();
        log.info("Manual commit requested: txId={}, operator={}, remark={}", txId, request.getOperator(), request.getRemark());

        try {
            TransactionLog txLog = validateTransaction(txId);
            storeService.recordRecovery(txId, 3, txLog.getStatus(), null,
                    "Manual commit by " + request.getOperator() + ": " + request.getRemark());

            TransactionType type = TransactionType.of(txLog.getTransactionType());
            transactionCoordinator.commitTransaction(txId, type);

            return MonitorDTO.ManualOperationResult.builder()
                    .success(true)
                    .txId(txId)
                    .operationType("COMMIT")
                    .message("事务手动提交成功")
                    .operationTime(LocalDateTime.now())
                    .build();
        } catch (Exception e) {
            log.error("Manual commit failed: {}", txId, e);
            return MonitorDTO.ManualOperationResult.builder()
                    .success(false)
                    .txId(txId)
                    .operationType("COMMIT")
                    .message("手动提交失败: " + e.getMessage())
                    .operationTime(LocalDateTime.now())
                    .build();
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public MonitorDTO.ManualOperationResult manualRollback(MonitorDTO.ManualOperationRequest request) {
        String txId = request.getTxId();
        log.info("Manual rollback requested: txId={}, operator={}, remark={}", txId, request.getOperator(), request.getRemark());

        try {
            TransactionLog txLog = validateTransaction(txId);
            storeService.recordRecovery(txId, 3, txLog.getStatus(), null,
                    "Manual rollback by " + request.getOperator() + ": " + request.getRemark());

            TransactionType type = TransactionType.of(txLog.getTransactionType());
            transactionCoordinator.rollbackTransaction(txId, type);

            return MonitorDTO.ManualOperationResult.builder()
                    .success(true)
                    .txId(txId)
                    .operationType("ROLLBACK")
                    .message("事务手动回滚成功")
                    .operationTime(LocalDateTime.now())
                    .build();
        } catch (Exception e) {
            log.error("Manual rollback failed: {}", txId, e);
            return MonitorDTO.ManualOperationResult.builder()
                    .success(false)
                    .txId(txId)
                    .operationType("ROLLBACK")
                    .message("手动回滚失败: " + e.getMessage())
                    .operationTime(LocalDateTime.now())
                    .build();
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public MonitorDTO.ManualOperationResult manualRetry(MonitorDTO.ManualOperationRequest request) {
        String txId = request.getTxId();
        log.info("Manual retry requested: txId={}, operator={}, remark={}", txId, request.getOperator(), request.getRemark());

        try {
            TransactionLog txLog = validateTransaction(txId);
            List<ParticipantLog> participants = storeService.getParticipants(txId);

            storeService.recordRecovery(txId, 3, txLog.getStatus(), null,
                    "Manual retry by " + request.getOperator() + ": " + request.getRemark());
            storeService.incrementTransactionRetry(txId);

            TransactionType type = TransactionType.of(txLog.getTransactionType());
            TransactionStatus status = TransactionStatus.of(txLog.getStatus());

            if (type == TransactionType.TCC) {
                if (status == TransactionStatus.CONFIRMING) {
                    for (ParticipantLog p : participants) {
                        if (p.getStatus() == 4) {
                            tccTransactionManager.retryFailedConfirm(txId, p);
                        }
                    }
                } else if (status == TransactionStatus.CANCELLING) {
                    for (ParticipantLog p : participants) {
                        if (p.getStatus() == 6) {
                            tccTransactionManager.retryFailedCancel(txId, p);
                        }
                    }
                } else {
                    tccTransactionManager.rollback(txId);
                }
            } else if (type == TransactionType.SAGA) {
                sagaTransactionManager.rollback(txId);
            } else if (type == TransactionType.XA) {
                xaTransactionManager.rollback(txId);
            }

            return MonitorDTO.ManualOperationResult.builder()
                    .success(true)
                    .txId(txId)
                    .operationType("RETRY")
                    .message("事务重试成功")
                    .operationTime(LocalDateTime.now())
                    .build();
        } catch (Exception e) {
            log.error("Manual retry failed: {}", txId, e);
            return MonitorDTO.ManualOperationResult.builder()
                    .success(false)
                    .txId(txId)
                    .operationType("RETRY")
                    .message("重试失败: " + e.getMessage())
                    .operationTime(LocalDateTime.now())
                    .build();
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public MonitorDTO.ManualOperationResult forceFail(MonitorDTO.ManualOperationRequest request) {
        String txId = request.getTxId();
        log.info("Force fail requested: txId={}, operator={}, remark={}", txId, request.getOperator(), request.getRemark());

        try {
            TransactionLog txLog = validateTransaction(txId);
            storeService.recordRecovery(txId, 3, txLog.getStatus(), TransactionStatus.FAILED.getCode(),
                    "Force fail by " + request.getOperator() + ": " + request.getRemark());
            storeService.updateTransactionWithError(txId, TransactionStatus.FAILED,
                    "手动标记失败: " + request.getRemark());

            return MonitorDTO.ManualOperationResult.builder()
                    .success(true)
                    .txId(txId)
                    .operationType("FORCE_FAIL")
                    .message("事务已手动标记为失败")
                    .operationTime(LocalDateTime.now())
                    .build();
        } catch (Exception e) {
            log.error("Force fail failed: {}", txId, e);
            return MonitorDTO.ManualOperationResult.builder()
                    .success(false)
                    .txId(txId)
                    .operationType("FORCE_FAIL")
                    .message("操作失败: " + e.getMessage())
                    .operationTime(LocalDateTime.now())
                    .build();
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public MonitorDTO.ManualOperationResult forceSuccess(MonitorDTO.ManualOperationRequest request) {
        String txId = request.getTxId();
        log.info("Force success requested: txId={}, operator={}, remark={}", txId, request.getOperator(), request.getRemark());

        try {
            TransactionLog txLog = validateTransaction(txId);
            storeService.recordRecovery(txId, 3, txLog.getStatus(), TransactionStatus.SUCCESS.getCode(),
                    "Force success by " + request.getOperator() + ": " + request.getRemark());
            storeService.updateTransactionStatus(txId, TransactionStatus.SUCCESS);

            return MonitorDTO.ManualOperationResult.builder()
                    .success(true)
                    .txId(txId)
                    .operationType("FORCE_SUCCESS")
                    .message("事务已手动标记为成功")
                    .operationTime(LocalDateTime.now())
                    .build();
        } catch (Exception e) {
            log.error("Force success failed: {}", txId, e);
            return MonitorDTO.ManualOperationResult.builder()
                    .success(false)
                    .txId(txId)
                    .operationType("FORCE_SUCCESS")
                    .message("操作失败: " + e.getMessage())
                    .operationTime(LocalDateTime.now())
                    .build();
        }
    }

    private TransactionLog validateTransaction(String txId) {
        TransactionLog txLog = storeService.getTransaction(txId);
        if (txLog == null) {
            throw new TxException("Transaction not found: " + txId);
        }

        TransactionStatus status = TransactionStatus.of(txLog.getStatus());
        if (status == TransactionStatus.SUCCESS || status == TransactionStatus.FAILED) {
            throw new TxException("Transaction already finished, status: " + status);
        }

        return txLog;
    }
}
