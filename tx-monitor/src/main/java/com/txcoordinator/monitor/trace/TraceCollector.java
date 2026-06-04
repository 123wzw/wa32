package com.txcoordinator.monitor.trace;

import com.alibaba.fastjson.JSON;
import com.txcoordinator.common.dto.MonitorDTO;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Slf4j
public class TraceCollector {

    private static final int MAX_TRACE_SIZE = 10000;
    private static final Map<String, List<SpanData>> TRACE_STORAGE = new ConcurrentHashMap<>();
    private static final List<SpanData> SPAN_HISTORY = new CopyOnWriteArrayList<>();

    public static void collect(String operation, String spanId, String parentSpanId,
                               long startTime, long duration, String status) {
        String traceId = TraceContext.getTraceId();
        String txId = TraceContext.getTxId();
        String nodeId = TraceContext.getNodeId();

        SpanData span = new SpanData();
        span.traceId = traceId;
        span.txId = txId;
        span.spanId = spanId;
        span.parentSpanId = parentSpanId;
        span.operation = operation;
        span.serviceName = "tx-coordinator";
        span.startTime = new Date(startTime);
        span.endTime = new Date(startTime + duration);
        span.duration = duration;
        span.status = status;
        span.nodeId = nodeId;
        span.tags = TraceContext.getContext();

        TRACE_STORAGE.compute(traceId, (k, v) -> {
            if (v == null) {
                v = new ArrayList<>();
            }
            v.add(span);
            if (v.size() > 100) {
                v.remove(0);
            }
            return v;
        });

        SPAN_HISTORY.add(span);
        if (SPAN_HISTORY.size() > MAX_TRACE_SIZE) {
            SPAN_HISTORY.remove(0);
        }

        log.trace("[TRACE] traceId={}, spanId={}, operation={}, duration={}ms, status={}",
                traceId, spanId, operation, duration, status);
    }

    public static MonitorDTO.TransactionTrace getTraceTree(String traceId) {
        List<SpanData> spans = TRACE_STORAGE.get(traceId);
        if (spans == null || spans.isEmpty()) {
            return null;
        }

        Map<String, MonitorDTO.TransactionTrace> traceMap = new HashMap<>();
        MonitorDTO.TransactionTrace root = null;

        for (SpanData span : spans) {
            MonitorDTO.TransactionTrace trace = MonitorDTO.TransactionTrace.builder()
                    .traceId(span.traceId)
                    .txId(span.txId)
                    .parentSpanId(span.parentSpanId)
                    .spanId(span.spanId)
                    .serviceName(span.serviceName)
                    .operation(span.operation)
                    .startTime(span.startTime.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime())
                    .endTime(span.endTime.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime())
                    .duration(span.duration)
                    .status(span.status)
                    .tags(span.tags)
                    .children(new ArrayList<>())
                    .build();

            traceMap.put(span.spanId, trace);

            if (span.parentSpanId == null) {
                root = trace;
            }
        }

        for (SpanData span : spans) {
            if (span.parentSpanId != null) {
                MonitorDTO.TransactionTrace parent = traceMap.get(span.parentSpanId);
                MonitorDTO.TransactionTrace child = traceMap.get(span.spanId);
                if (parent != null && child != null) {
                    parent.getChildren().add(child);
                }
            }
        }

        return root;
    }

    public static List<MonitorDTO.TransactionTrace> searchTraces(String txId, String serviceName,
                                                                 LocalDateTime startTime, LocalDateTime endTime, int limit) {
        List<MonitorDTO.TransactionTrace> result = new ArrayList<>();
        Set<String> addedTraceIds = new HashSet<>();

        Date startDate = startTime != null ? Date.from(startTime.atZone(ZoneId.systemDefault()).toInstant()) : null;
        Date endDate = endTime != null ? Date.from(endTime.atZone(ZoneId.systemDefault()).toInstant()) : null;

        for (int i = SPAN_HISTORY.size() - 1; i >= 0 && result.size() < limit; i--) {
            SpanData span = SPAN_HISTORY.get(i);

            if (txId != null && !txId.equals(span.txId)) {
                continue;
            }
            if (serviceName != null && !serviceName.equals(span.serviceName)) {
                continue;
            }
            if (startDate != null && span.startTime.before(startDate)) {
                continue;
            }
            if (endDate != null && span.endTime.after(endDate)) {
                continue;
            }

            if (!addedTraceIds.contains(span.traceId)) {
                MonitorDTO.TransactionTrace trace = getTraceTree(span.traceId);
                if (trace != null) {
                    result.add(trace);
                    addedTraceIds.add(span.traceId);
                }
            }
        }

        return result;
    }

    public static String getTraceJson(String traceId) {
        MonitorDTO.TransactionTrace trace = getTraceTree(traceId);
        return trace != null ? JSON.toJSONString(trace) : null;
    }

    @lombok.Data
    public static class SpanData {
        String traceId;
        String txId;
        String spanId;
        String parentSpanId;
        String operation;
        String serviceName;
        Date startTime;
        Date endTime;
        long duration;
        String status;
        String nodeId;
        Map<String, String> tags;
    }
}
