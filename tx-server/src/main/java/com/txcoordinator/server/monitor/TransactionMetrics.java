package com.txcoordinator.server.monitor;

import com.txcoordinator.common.enums.TransactionStatus;
import com.txcoordinator.common.enums.TransactionType;
import com.txcoordinator.store.service.TransactionStoreService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.util.concurrent.atomic.AtomicLong;

@Slf4j
@Component
public class TransactionMetrics {
    private final MeterRegistry meterRegistry;
    private final TransactionStoreService storeService;

    private final Counter tccTransactionCounter;
    private final Counter sagaTransactionCounter;
    private final Counter xaTransactionCounter;
    private final Counter successTransactionCounter;
    private final Counter failedTransactionCounter;
    private final Counter rollbackTransactionCounter;

    private final AtomicLong pendingTransactions = new AtomicLong(0);
    private final AtomicLong successTransactions = new AtomicLong(0);
    private final AtomicLong failedTransactions = new AtomicLong(0);

    public TransactionMetrics(MeterRegistry meterRegistry, TransactionStoreService storeService) {
        this.meterRegistry = meterRegistry;
        this.storeService = storeService;

        this.tccTransactionCounter = Counter.builder("tx.coordinator.tcc.total")
                .description("Total TCC transactions")
                .register(meterRegistry);

        this.sagaTransactionCounter = Counter.builder("tx.coordinator.saga.total")
                .description("Total SAGA transactions")
                .register(meterRegistry);

        this.xaTransactionCounter = Counter.builder("tx.coordinator.xa.total")
                .description("Total XA transactions")
                .register(meterRegistry);

        this.successTransactionCounter = Counter.builder("tx.coordinator.success.total")
                .description("Total successful transactions")
                .register(meterRegistry);

        this.failedTransactionCounter = Counter.builder("tx.coordinator.failed.total")
                .description("Total failed transactions")
                .register(meterRegistry);

        this.rollbackTransactionCounter = Counter.builder("tx.coordinator.rollback.total")
                .description("Total rolled back transactions")
                .register(meterRegistry);
    }

    @PostConstruct
    public void init() {
        Gauge.builder("tx.coordinator.pending.gauge", pendingTransactions, AtomicLong::get)
                .description("Pending transactions gauge")
                .register(meterRegistry);

        Gauge.builder("tx.coordinator.success.gauge", successTransactions, AtomicLong::get)
                .description("Successful transactions gauge")
                .register(meterRegistry);

        Gauge.builder("tx.coordinator.failed.gauge", failedTransactions, AtomicLong::get)
                .description("Failed transactions gauge")
                .register(meterRegistry);
    }

    public void recordTransaction(TransactionType type, TransactionStatus status) {
        switch (type) {
            case TCC:
                tccTransactionCounter.increment();
                break;
            case SAGA:
                sagaTransactionCounter.increment();
                break;
            case XA:
                xaTransactionCounter.increment();
                break;
        }

        if (status == TransactionStatus.SUCCESS) {
            successTransactionCounter.increment();
            successTransactions.incrementAndGet();
        } else if (status == TransactionStatus.FAILED || status == TransactionStatus.TIMEOUT) {
            failedTransactionCounter.increment();
            failedTransactions.incrementAndGet();
        }
    }

    public void recordRollback() {
        rollbackTransactionCounter.increment();
    }
}
