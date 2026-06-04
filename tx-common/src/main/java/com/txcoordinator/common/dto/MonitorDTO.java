package com.txcoordinator.common.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Data
public class MonitorDTO implements Serializable {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DashboardOverview implements Serializable {
        private long totalTransactions;
        private long successTransactions;
        private long failedTransactions;
        private long processingTransactions;
        private long timeoutTransactions;
        private double successRate;
        private double avgProcessingTime;
        private long tps;
        private long activeNodes;
        private Map<String, Long> transactionTypeStats;
        private Map<String, Long> statusStats;
        private LocalDateTime lastUpdateTime;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TransactionTrend implements Serializable {
        private LocalDateTime time;
        private long totalCount;
        private long successCount;
        private long failedCount;
        private double avgResponseTime;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ParticipantPerformance implements Serializable {
        private String serviceName;
        private long totalCalls;
        private long successCalls;
        private long failedCalls;
        private double successRate;
        private double avgResponseTime;
        private double p95ResponseTime;
        private double p99ResponseTime;
        private long timeoutCount;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AlertInfo implements Serializable {
        private String alertId;
        private String alertType;
        private String alertLevel;
        private String title;
        private String message;
        private String txId;
        private String serviceName;
        private LocalDateTime createTime;
        private boolean resolved;
        private LocalDateTime resolveTime;
        private String resolveRemark;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ClusterNodeInfo implements Serializable {
        private String nodeId;
        private String nodeName;
        private String host;
        private int port;
        private String status;
        private LocalDateTime registerTime;
        private LocalDateTime lastHeartbeat;
        private long handledTransactions;
        private double cpuUsage;
        private double memoryUsage;
        private boolean isLeader;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TransactionTrace implements Serializable {
        private String traceId;
        private String txId;
        private String parentSpanId;
        private String spanId;
        private String serviceName;
        private String operation;
        private LocalDateTime startTime;
        private LocalDateTime endTime;
        private long duration;
        private String status;
        private Map<String, String> tags;
        private List<TransactionTrace> children;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LogEntry implements Serializable {
        private String traceId;
        private String txId;
        private String level;
        private String logger;
        private String message;
        private LocalDateTime timestamp;
        private String thread;
        private String nodeId;
        private Map<String, String> context;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ManualOperationRequest implements Serializable {
        private String txId;
        private String operationType;
        private String operator;
        private String remark;
        private Map<String, Object> params;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ManualOperationResult implements Serializable {
        private boolean success;
        private String txId;
        private String operationType;
        private String message;
        private LocalDateTime operationTime;
    }
}
