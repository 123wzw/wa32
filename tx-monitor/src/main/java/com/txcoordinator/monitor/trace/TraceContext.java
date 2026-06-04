package com.txcoordinator.monitor.trace;

import org.slf4j.MDC;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class TraceContext {

    public static final String TRACE_ID = "traceId";
    public static final String TX_ID = "txId";
    public static final String SPAN_ID = "spanId";
    public static final String PARENT_SPAN_ID = "parentSpanId";
    public static final String NODE_ID = "nodeId";

    private static final ThreadLocal<Map<String, String>> CONTEXT = ThreadLocal.withInitial(ConcurrentHashMap::new);

    public static String generateTraceId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    public static String generateSpanId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    public static void set(String key, String value) {
        CONTEXT.get().put(key, value);
        MDC.put(key, value);
    }

    public static String get(String key) {
        return CONTEXT.get().get(key);
    }

    public static String getTraceId() {
        String traceId = get(TRACE_ID);
        if (traceId == null) {
            traceId = generateTraceId();
            setTraceId(traceId);
        }
        return traceId;
    }

    public static void setTraceId(String traceId) {
        set(TRACE_ID, traceId);
    }

    public static String getTxId() {
        return get(TX_ID);
    }

    public static void setTxId(String txId) {
        set(TX_ID, txId);
    }

    public static String getSpanId() {
        return get(SPAN_ID);
    }

    public static void setSpanId(String spanId) {
        set(SPAN_ID, spanId);
    }

    public static String getParentSpanId() {
        return get(PARENT_SPAN_ID);
    }

    public static void setParentSpanId(String parentSpanId) {
        set(PARENT_SPAN_ID, parentSpanId);
    }

    public static String getNodeId() {
        return get(NODE_ID);
    }

    public static void setNodeId(String nodeId) {
        set(NODE_ID, nodeId);
    }

    public static Map<String, String> getContext() {
        return new ConcurrentHashMap<>(CONTEXT.get());
    }

    public static void setContext(Map<String, String> context) {
        clear();
        if (context != null) {
            context.forEach((k, v) -> {
                CONTEXT.get().put(k, v);
                MDC.put(k, v);
            });
        }
    }

    public static void clear() {
        CONTEXT.get().clear();
        MDC.remove(TRACE_ID);
        MDC.remove(TX_ID);
        MDC.remove(SPAN_ID);
        MDC.remove(PARENT_SPAN_ID);
        MDC.remove(NODE_ID);
    }

    public static TraceScope startSpan(String operation) {
        return new TraceScope(operation);
    }

    public static TraceScope startSpan(String operation, String parentSpanId) {
        return new TraceScope(operation, parentSpanId);
    }

    public static class TraceScope implements AutoCloseable {
        private final String operation;
        private final String spanId;
        private final String parentSpanId;
        private final long startTime;
        private String status = "SUCCESS";

        public TraceScope(String operation) {
            this(operation, TraceContext.getSpanId());
        }

        public TraceScope(String operation, String parentSpanId) {
            this.operation = operation;
            this.spanId = generateSpanId();
            this.parentSpanId = parentSpanId;
            this.startTime = System.currentTimeMillis();

            TraceContext.setParentSpanId(parentSpanId);
            TraceContext.setSpanId(spanId);
        }

        public void markSuccess() {
            this.status = "SUCCESS";
        }

        public void markFailed() {
            this.status = "FAILED";
        }

        public String getSpanId() {
            return spanId;
        }

        @Override
        public void close() {
            long duration = System.currentTimeMillis() - startTime;
            TraceCollector.collect(operation, spanId, parentSpanId, startTime, duration, status);
            if (parentSpanId != null) {
                TraceContext.setSpanId(parentSpanId);
            }
        }
    }
}
