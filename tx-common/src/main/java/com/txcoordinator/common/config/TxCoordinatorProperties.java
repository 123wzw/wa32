package com.txcoordinator.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "tx.coordinator")
public class TxCoordinatorProperties {

    private TccConfig tcc = new TccConfig();

    private SagaConfig saga = new SagaConfig();

    private XaConfig xa = new XaConfig();

    private RetryConfig retry = new RetryConfig();

    private TimeoutConfig timeout = new TimeoutConfig();

    private RecoveryConfig recovery = new RecoveryConfig();

    private IdempotentConfig idempotent = new IdempotentConfig();

    private ThreadPoolConfig threadPool = new ThreadPoolConfig();

    @Data
    public static class TccConfig {
        private boolean enabled = true;
        private int confirmTimeout = 30;
        private int cancelTimeout = 30;
    }

    @Data
    public static class SagaConfig {
        private boolean enabled = true;
        private int forwardTimeout = 60;
        private int compensateTimeout = 60;
    }

    @Data
    public static class XaConfig {
        private boolean enabled = true;
        private int prepareTimeout = 60;
        private int commitTimeout = 30;
    }

    @Data
    public static class RetryConfig {
        private int maxRetryCount = 3;
        private int retryIntervalSeconds = 5;
        private int retryBackoffMultiplier = 2;
        private int maxRetryIntervalSeconds = 300;
    }

    @Data
    public static class TimeoutConfig {
        private int defaultTimeoutSeconds = 60;
        private int checkIntervalSeconds = 10;
        private boolean autoRollback = true;
    }

    @Data
    public static class RecoveryConfig {
        private boolean enabled = true;
        private boolean startupRecovery = true;
        private int recoveryIntervalSeconds = 60;
        private int maxRecoveryCount = 10;
    }

    @Data
    public static class IdempotentConfig {
        private boolean enabled = true;
        private int expireHours = 24;
        private String headerKey = "X-Idempotent-Key";
    }

    @Data
    public static class ThreadPoolConfig {
        private int corePoolSize = 10;
        private int maxPoolSize = 50;
        private int queueCapacity = 1000;
        private int keepAliveSeconds = 60;
        private String threadNamePrefix = "tx-coordinator-";
    }
}
