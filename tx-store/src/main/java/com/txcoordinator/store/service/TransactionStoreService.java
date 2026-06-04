package com.txcoordinator.store.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.txcoordinator.common.enums.TransactionStatus;
import com.txcoordinator.store.entity.ParticipantLog;
import com.txcoordinator.store.entity.RecoveryLog;
import com.txcoordinator.store.entity.TransactionLog;
import com.txcoordinator.store.mapper.ParticipantLogMapper;
import com.txcoordinator.store.mapper.RecoveryLogMapper;
import com.txcoordinator.store.mapper.TransactionLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.InetAddress;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class TransactionStoreService {
    private final TransactionLogMapper transactionLogMapper;
    private final ParticipantLogMapper participantLogMapper;
    private final RecoveryLogMapper recoveryLogMapper;

    @Transactional(rollbackFor = Exception.class)
    public void createTransaction(TransactionLog transactionLog, List<ParticipantLog> participants) {
        transactionLogMapper.insert(transactionLog);
        if (participants != null && !participants.isEmpty()) {
            for (ParticipantLog participant : participants) {
                participantLogMapper.insert(participant);
            }
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateTransactionStatus(String txId, TransactionStatus status) {
        LambdaUpdateWrapper<TransactionLog> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(TransactionLog::getTxId, txId)
                .set(TransactionLog::getStatus, status.getCode())
                .set(TransactionLog::getUpdateTime, LocalDateTime.now());
        transactionLogMapper.update(null, wrapper);
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateTransactionWithError(String txId, TransactionStatus status, String errorMsg) {
        LambdaUpdateWrapper<TransactionLog> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(TransactionLog::getTxId, txId)
                .set(TransactionLog::getStatus, status.getCode())
                .set(TransactionLog::getUpdateTime, LocalDateTime.now())
                .set(TransactionLog::getErrorMsg, errorMsg)
                .setSql("retry_count = retry_count + 1");
        transactionLogMapper.update(null, wrapper);
    }

    @Transactional(rollbackFor = Exception.class)
    public void incrementTransactionRetry(String txId) {
        LambdaUpdateWrapper<TransactionLog> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(TransactionLog::getTxId, txId)
                .setSql("retry_count = retry_count + 1");
        transactionLogMapper.update(null, wrapper);
    }

    public TransactionLog getTransaction(String txId) {
        return transactionLogMapper.selectById(txId);
    }

    public List<ParticipantLog> getParticipants(String txId) {
        return participantLogMapper.findByTxId(txId);
    }

    public ParticipantLog getParticipant(Long participantId) {
        return participantLogMapper.selectById(participantId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateParticipantStatus(Long participantId, Integer status, String responseData, String errorMsg) {
        LambdaUpdateWrapper<ParticipantLog> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(ParticipantLog::getId, participantId)
                .set(ParticipantLog::getStatus, status)
                .set(ParticipantLog::getUpdateTime, LocalDateTime.now());
        if (responseData != null) {
            wrapper.set(ParticipantLog::getResponseData, responseData);
        }
        if (errorMsg != null) {
            wrapper.set(ParticipantLog::getErrorMsg, errorMsg);
        }
        participantLogMapper.update(null, wrapper);
    }

    @Transactional(rollbackFor = Exception.class)
    public void incrementParticipantRetry(Long participantId) {
        LambdaUpdateWrapper<ParticipantLog> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(ParticipantLog::getId, participantId)
                .setSql("retry_count = retry_count + 1");
        participantLogMapper.update(null, wrapper);
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateParticipantNextRetryTime(Long participantId, LocalDateTime nextRetryTime) {
        LambdaUpdateWrapper<ParticipantLog> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(ParticipantLog::getId, participantId)
                .set(ParticipantLog::getNextRetryTime, nextRetryTime)
                .set(ParticipantLog::getUpdateTime, LocalDateTime.now());
        participantLogMapper.update(null, wrapper);
    }

    public List<TransactionLog> findTimeoutTransactions(LocalDateTime expireTime) {
        return transactionLogMapper.findTimeoutTransactions(expireTime);
    }

    public List<ParticipantLog> findPendingRetryParticipants(LocalDateTime now) {
        return participantLogMapper.findPendingRetryParticipants(now);
    }

    public List<TransactionLog> findPendingTransactions(int maxRetry, int limit) {
        return transactionLogMapper.findPendingTransactions(maxRetry, limit);
    }

    public List<TransactionLog> findUnfinishedTransactions() {
        LambdaQueryWrapper<TransactionLog> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(TransactionLog::getStatus,
                TransactionStatus.TRYING.getCode(),
                TransactionStatus.CONFIRMING.getCode(),
                TransactionStatus.CANCELLING.getCode(),
                TransactionStatus.COMMITTING.getCode(),
                TransactionStatus.ROLLING_BACK.getCode()
        );
        return transactionLogMapper.selectList(wrapper);
    }

    public List<TransactionLog> getTransactionByStatus(TransactionStatus status) {
        LambdaQueryWrapper<TransactionLog> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(TransactionLog::getStatus, status.getCode());
        return transactionLogMapper.selectList(wrapper);
    }

    @Transactional(rollbackFor = Exception.class)
    public void recordRecovery(String txId, Integer recoveryType, Integer beforeStatus, Integer afterStatus, String remark) {
        RecoveryLog recoveryLog = new RecoveryLog();
        recoveryLog.setTxId(txId);
        recoveryLog.setRecoveryType(recoveryType);
        recoveryLog.setBeforeStatus(beforeStatus);
        recoveryLog.setAfterStatus(afterStatus);
        recoveryLog.setOperator(getHostName());
        recoveryLog.setCreateTime(LocalDateTime.now());
        recoveryLog.setRemark(remark);
        recoveryLogMapper.insert(recoveryLog);
    }

    private String getHostName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "unknown";
        }
    }
}
