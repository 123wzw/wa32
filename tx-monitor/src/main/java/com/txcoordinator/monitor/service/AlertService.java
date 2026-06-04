package com.txcoordinator.monitor.service;

import com.txcoordinator.common.config.TxCoordinatorProperties;
import com.txcoordinator.common.dto.MonitorDTO;
import com.txcoordinator.common.enums.TransactionStatus;
import com.txcoordinator.store.entity.TransactionLog;
import com.txcoordinator.store.mapper.TransactionLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Slf4j
@Service
@RequiredArgsConstructor
public class AlertService {

    private final TransactionLogMapper transactionLogMapper;
    private final TxCoordinatorProperties properties;

    private final List<MonitorDTO.AlertInfo> alertHistory = new CopyOnWriteArrayList<>();
    private final Map<String, MonitorDTO.AlertInfo> activeAlerts = new ConcurrentHashMap<>();

    public void checkAndSendAlerts() {
        checkTimeoutAlerts();
        checkFailedAlerts();
        checkHighFailureRateAlerts();
    }

    private void checkTimeoutAlerts() {
        LocalDateTime fiveMinutesAgo = LocalDateTime.now().minusMinutes(5);
        List<TransactionLog> timeoutTx = transactionLogMapper.selectList(
            new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<TransactionLog>()
                .eq(TransactionLog::getStatus, TransactionStatus.TIMEOUT.getCode())
                .ge(TransactionLog::getUpdateTime, fiveMinutesAgo)
        );

        for (TransactionLog tx : timeoutTx) {
            String alertId = "TIMEOUT-" + tx.getTxId();
            if (!activeAlerts.containsKey(alertId)) {
                MonitorDTO.AlertInfo alert = MonitorDTO.AlertInfo.builder()
                        .alertId(alertId)
                        .alertType("TRANSACTION_TIMEOUT")
                        .alertLevel("WARN")
                        .title("事务超时告警")
                        .message("事务 " + tx.getTxId() + " 执行超时，当前状态: " + TransactionStatus.of(tx.getStatus()).getDesc())
                        .txId(tx.getTxId())
                        .createTime(LocalDateTime.now())
                        .resolved(false)
                        .build();
                activeAlerts.put(alertId, alert);
                alertHistory.add(alert);
                sendAlert(alert);
            }
        }
    }

    private void checkFailedAlerts() {
        LocalDateTime fiveMinutesAgo = LocalDateTime.now().minusMinutes(5);
        List<TransactionLog> failedTx = transactionLogMapper.selectList(
            new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<TransactionLog>()
                .eq(TransactionLog::getStatus, TransactionStatus.FAILED.getCode())
                .ge(TransactionLog::getUpdateTime, fiveMinutesAgo)
        );

        for (TransactionLog tx : failedTx) {
            String alertId = "FAILED-" + tx.getTxId();
            if (!activeAlerts.containsKey(alertId)) {
                MonitorDTO.AlertInfo alert = MonitorDTO.AlertInfo.builder()
                        .alertId(alertId)
                        .alertType("TRANSACTION_FAILED")
                        .alertLevel("ERROR")
                        .title("事务失败告警")
                        .message("事务 " + tx.getTxId() + " 执行失败: " + tx.getErrorMsg())
                        .txId(tx.getTxId())
                        .createTime(LocalDateTime.now())
                        .resolved(false)
                        .build();
                activeAlerts.put(alertId, alert);
                alertHistory.add(alert);
                sendAlert(alert);
            }
        }
    }

    private void checkHighFailureRateAlerts() {
        LocalDateTime tenMinutesAgo = LocalDateTime.now().minusMinutes(10);
        long total = transactionLogMapper.selectCount(
            new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<TransactionLog>()
                .ge(TransactionLog::getCreateTime, tenMinutesAgo)
        );

        if (total < 10) {
            return;
        }

        long failed = transactionLogMapper.selectCount(
            new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<TransactionLog>()
                .eq(TransactionLog::getStatus, TransactionStatus.FAILED.getCode())
                .ge(TransactionLog::getCreateTime, tenMinutesAgo)
        );

        double failureRate = (failed * 100.0) / total;
        if (failureRate > 10) {
            String alertId = "HIGH_FAILURE_RATE-" + System.currentTimeMillis();
            MonitorDTO.AlertInfo alert = MonitorDTO.AlertInfo.builder()
                    .alertId(alertId)
                    .alertType("HIGH_FAILURE_RATE")
                    .alertLevel("CRITICAL")
                    .title("事务高失败率告警")
                    .message(String.format("最近10分钟事务失败率达%.2f%%，总事务数: %d, 失败数: %d",
                            failureRate, total, failed))
                    .createTime(LocalDateTime.now())
                    .resolved(false)
                    .build();
            activeAlerts.put(alertId, alert);
            alertHistory.add(alert);
            sendAlert(alert);
        }
    }

    private void sendAlert(MonitorDTO.AlertInfo alert) {
        log.warn("[ALERT] {} - {}: {}", alert.getAlertLevel(), alert.getTitle(), alert.getMessage());
    }

    public List<MonitorDTO.AlertInfo> getActiveAlerts() {
        return new ArrayList<>(activeAlerts.values());
    }

    public List<MonitorDTO.AlertInfo> getAlertHistory(int limit) {
        int start = Math.max(0, alertHistory.size() - limit);
        return new ArrayList<>(alertHistory.subList(start, alertHistory.size()));
    }

    public boolean resolveAlert(String alertId, String remark) {
        MonitorDTO.AlertInfo alert = activeAlerts.remove(alertId);
        if (alert != null) {
            alert.setResolved(true);
            alert.setResolveTime(LocalDateTime.now());
            alert.setResolveRemark(remark);
            log.info("Alert resolved: {}, remark: {}", alertId, remark);
            return true;
        }
        return false;
    }
}
