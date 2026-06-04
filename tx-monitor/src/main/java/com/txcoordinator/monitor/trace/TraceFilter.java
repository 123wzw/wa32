package com.txcoordinator.monitor.trace;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceFilter extends OncePerRequestFilter {

    public static final String HEADER_TRACE_ID = "X-Trace-Id";
    public static final String HEADER_SPAN_ID = "X-Span-Id";
    public static final String HEADER_PARENT_SPAN_ID = "X-Parent-Span-Id";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            String traceId = request.getHeader(HEADER_TRACE_ID);
            String parentSpanId = request.getHeader(HEADER_SPAN_ID);

            if (traceId != null && !traceId.isEmpty()) {
                TraceContext.setTraceId(traceId);
            } else {
                TraceContext.getTraceId();
            }

            if (parentSpanId != null && !parentSpanId.isEmpty()) {
                TraceContext.setParentSpanId(parentSpanId);
            }

            TraceContext.setSpanId(TraceContext.generateSpanId());

            String txId = request.getHeader("X-TX-ID");
            if (txId != null) {
                TraceContext.setTxId(txId);
            }

            response.setHeader(HEADER_TRACE_ID, TraceContext.getTraceId());
            response.setHeader(HEADER_SPAN_ID, TraceContext.getSpanId());

            try (TraceContext.TraceScope scope = TraceContext.startSpan("HTTP:" + request.getMethod() + ":" + request.getRequestURI())) {
                filterChain.doFilter(request, response);
            }

        } finally {
            TraceContext.clear();
        }
    }
}
