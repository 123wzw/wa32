package com.txcoordinator.monitor.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.txcoordinator.common.dto.MonitorDTO;
import com.txcoordinator.common.enums.TransactionStatus;
import com.txcoordinator.common.enums.TransactionType;
import com.txcoordinator.store.entity.ParticipantLog;
import com.txcoordinator.store.entity.TransactionLog;
import com.txcoordinator.store.mapper.ParticipantLogMapper;
import com.txcoordinator.store.mapper.TransactionLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MonitorService {

    private final TransactionLogMapper transactionLogMapper;
    private final ParticipantLogMapper participantLogMapper;

    public MonitorDTO.DashboardOverview getDashboardOverview() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime todayStart = now.truncatedTo(ChronoUnit.DAYS);
        LocalDateTime hourAgo = now.minusHours(1);

        long totalToday = transactionLogMapper.selectCount(
            new LambdaQueryWrapper<TransactionLog>()
                .ge(TransactionLog::getCreateTime, todayStart)
        );

        long successCount = transactionLogMapper.selectCount(
            new LambdaQueryWrapper<TransactionLog>()
                .eq(TransactionLog::getStatus, TransactionStatus.SUCCESS.getCode())
                .ge(TransactionLog::getCreateTime, todayStart)
        );

        long failedCount = transactionLogMapper.selectCount(
            new LambdaQueryWrapper<TransactionLog>()
                .in(TransactionLog::getStatus, TransactionStatus.FAILED.getCode(), TransactionStatus.TIMEOUT.getCode())
                .ge(TransactionLog::getCreateTime, todayStart)
        );

        long processingCount = transactionLogMapper.selectCount(
            new LambdaQueryWrapper<TransactionLog>()
                .in(TransactionLog::getStatus,
                    TransactionStatus.INIT.getCode(),
                    TransactionStatus.TRYING.getCode(),
                    TransactionStatus.CONFIRMING.getCode(),
                    TransactionStatus.CANCELLING.getCode(),
                    TransactionStatus.COMMITTING.getCode(),
                    TransactionStatus.ROLLING_BACK.getCode()
                )
        );

        long timeoutCount = transactionLogMapper.selectCount(
            new LambdaQueryWrapper<TransactionLog>()
                .eq(TransactionLog::getStatus, TransactionStatus.TIMEOUT.getCode())
                .ge(TransactionLog::getCreateTime, todayStart)
        );

        double successRate = totalToday > 0 ? (successCount * 100.0 / totalToday) : 100.0;

        long recentTps = transactionLogMapper.selectCount(
            new LambdaQueryWrapper<TransactionLog>()
                .ge(TransactionLog::getCreateTime, hourAgo)
        ) / 3600;

        Map<String, Long> typeStats = new HashMap<>();
        for (TransactionType type : TransactionType.values()) {
            long count = transactionLogMapper.selectCount(
                new LambdaQueryWrapper<TransactionLog>()
                    .eq(TransactionLog::getTransactionType, type.getCode())
                    .ge(TransactionLog::getCreateTime, todayStart)
            );
            typeStats.put(type.name(), count);
        }

        Map<String, Long> statusStats = new HashMap<>();
        for (TransactionStatus status : TransactionStatus.values()) {
            long count = transactionLogMapper.selectCount(
                new LambdaQueryWrapper<TransactionLog>()
                    .eq(TransactionLog::getStatus, status.getCode())
                    .ge(TransactionLog::getCreateTime, todayStart)
            );
            statusStats.put(status.name(), count);
        }

        return MonitorDTO.DashboardOverview.builder()
                .totalTransactions(totalToday)
                .successTransactions(successCount)
                .failedTransactions(failedCount)
                .processingTransactions(processingCount)
                .timeoutTransactions(timeoutCount)
                .successRate(Math.round(successRate * 100.0) / 100.0)
                .avgProcessingTime(calculateAvgProcessingTime(todayStart))
                .tps(recentTps)
                .activeNodes(1)
                .transactionTypeStats(typeStats)
                .statusStats(statusStats)
                .lastUpdateTime(now)
                .build();
    }

    private double calculateAvgProcessingTime(LocalDateTime startTime) {
        List<TransactionLog> completed = transactionLogMapper.selectList(
            new LambdaQueryWrapper<TransactionLog>()
                .in(TransactionLog::getStatus, TransactionStatus.SUCCESS.getCode(), TransactionStatus.FAILED.getCode())
                .ge(TransactionLog::getCreateTime, startTime)
                .last("LIMIT 1000")
        );

        if (completed.isEmpty()) {
            return 0.0;
        }

        long totalMs = 0;
        for (TransactionLog log : completed) {
            if (log.getCreateTime() != null && log.getUpdateTime() != null) {
                totalMs += ChronoUnit.MILLIS.between(log.getCreateTime(), log.getUpdateTime());
            }
        }

        return Math.round((totalMs * 1.0 / completed.size()) * 100.0) / 100.0;
    }

    public List<MonitorDTO.TransactionTrend> getTransactionTrend(int hours) {
        List<MonitorDTO.TransactionTrend> trends = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();

        for (int i = hours; i >= 0; i--) {
            LocalDateTime start = now.minusHours(i).truncatedTo(ChronoUnit.HOURS);
            LocalDateTime end = start.plusHours(1);

            long total = transactionLogMapper.selectCount(
                new LambdaQueryWrapper<TransactionLog>()
                    .ge(TransactionLog::getCreateTime, start)
                    .lt(TransactionLog::getCreateTime, end)
            );

            long success = transactionLogMapper.selectCount(
                new LambdaQueryWrapper<TransactionLog>()
                    .eq(TransactionLog::getStatus, TransactionStatus.SUCCESS.getCode())
                    .ge(TransactionLog::getCreateTime, start)
                    .lt(TransactionLog::getCreateTime, end)
            );

            long failed = transactionLogMapper.selectCount(
                new LambdaQueryWrapper<TransactionLog>()
                    .in(TransactionLog::getStatus, TransactionStatus.FAILED.getCode(), TransactionStatus.TIMEOUT.getCode())
                    .ge(TransactionLog::getCreateTime, start)
                    .lt(TransactionLog::getCreateTime, end)
            );

            double avgTime = calculateAvgProcessingTime(start);

            trends.add(MonitorDTO.TransactionTrend.builder()
                    .time(start)
                    .totalCount(total)
                    .successCount(success)
                    .failedCount(failed)
                    .avgResponseTime(avgTime)
                    .build());
        }

        return trends;
    }

    public List<MonitorDTO.ParticipantPerformance> getParticipantPerformance() {
        List<ParticipantLog> participants = participantLogMapper.selectList(
            new LambdaQueryWrapper<ParticipantLog>()
                .ge(ParticipantLog::getCreateTime, LocalDateTime.now().minusDays(1))
        );

        Map<String, List<ParticipantLog>> grouped = participants.stream()
                .collect(Collectors.groupingBy(ParticipantLog::getServiceName));

        List<MonitorDTO.ParticipantPerformance> result = new ArrayList<>();
        for (Map.Entry<String, List<ParticipantLog>> entry : grouped.entrySet()) {
            String serviceName = entry.getKey();
            List<ParticipantLog> logs = entry.getValue();

            long total = logs.size();
            long success = logs.stream().filter(p ->
                p.getStatus() == 1 || p.getStatus() == 3 || p.getStatus() == 5 || p.getStatus() == 7 || p.getStatus() == 9
            ).count();
            long failed = total - success;
            long timeout = logs.stream().filter(p -> p.getStatus() == 2 || p.getStatus() == 4 || p.getStatus() == 6).count();

            double successRate = total > 0 ? (success * 100.0 / total) : 100.0;

            List<Long> durations = logs.stream()
                    .filter(p -> p.getCreateTime() != null && p.getUpdateTime() != null)
                    .map(p -> ChronoUnit.MILLIS.between(p.getCreateTime(), p.getUpdateTime()))
                    .sorted()
                    .collect(Collectors.toList());

            double avg = durations.isEmpty() ? 0 : durations.stream().mapToLong(Long::longValue).average().orElse(0);
            double p95 = calculatePercentile(durations, 95);
            double p99 = calculatePercentile(durations, 99);

            result.add(MonitorDTO.ParticipantPerformance.builder()
                    .serviceName(serviceName)
                    .totalCalls(total)
                    .successCalls(success)
                    .failedCalls(failed)
                    .successRate(Math.round(successRate * 100.0) / 100.0)
                    .avgResponseTime(Math.round(avg * 100.0) / 100.0)
                    .p95ResponseTime(p95)
                    .p99ResponseTime(p99)
                    .timeoutCount(timeout)
                    .build());
        }

        result.sort((a, b) -> Long.compare(b.getTotalCalls(), a.getTotalCalls()));
        return result;
    }

    private double calculatePercentile(List<Long> sortedList, int percentile) {
        if (sortedList.isEmpty()) {
            return 0.0;
        }
        int index = (int) Math.ceil(percentile / 100.0 * sortedList.size()) - 1;
        if (index < 0) {
            index = 0;
        }
        if (index >= sortedList.size()) {
            index = sortedList.size() - 1;
        }
        return sortedList.get(index);
    }

    public List<MonitorDTO.AlertInfo> getActiveAlerts() {
        List<MonitorDTO.AlertInfo> alerts = new ArrayList<>();

        List<TransactionLog> timeoutTx = transactionLogMapper.selectList(
            new LambdaQueryWrapper<TransactionLog>()
                .eq(TransactionLog::getStatus, TransactionStatus.TIMEOUT.getCode())
                .ge(TransactionLog::getCreateTime, LocalDateTime.now().minusHours(1))
        );

        for (TransactionLog tx : timeoutTx) {
            alerts.add(MonitorDTO.AlertInfo.builder()
                    .alertId("ALERT-TIMEOUT-" + tx.getTxId())
                    .alertType("TIMEOUT")
                    .alertLevel("WARN")
                    .title("事务执行超时")
                    .message("事务 " + tx.getTxId() + " 执行超时，已自动回滚")
                    .txId(tx.getTxId())
                    .createTime(tx.getUpdateTime())
                    .resolved(false)
                    .build());
        }

        List<TransactionLog> failedTx = transactionLogMapper.selectList(
            new LambdaQueryWrapper<TransactionLog>()
                .eq(TransactionLog::getStatus, TransactionStatus.FAILED.getCode())
                .ge(TransactionLog::getCreateTime, LocalDateTime.now().minusHours(1))
                .last("LIMIT 20")
        );

        for (TransactionLog tx : failedTx) {
            alerts.add(MonitorDTO.AlertInfo.builder()
                    .alertId("ALERT-FAILED-" + tx.getTxId())
                    .alertType("FAILED")
                    .alertLevel("ERROR")
                    .title("事务执行失败")
                    .message("事务 " + tx.getTxId() + " 执行失败: " + tx.getErrorMsg())
                    .txId(tx.getTxId())
                    .createTime(tx.getUpdateTime())
                    .resolved(false)
                    .build());
        }

        alerts.sort((a, b) -> b.getCreateTime().compareTo(a.getCreateTime()));
        return alerts;
    }
}
