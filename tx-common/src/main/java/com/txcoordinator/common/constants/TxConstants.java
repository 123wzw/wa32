package com.txcoordinator.common.constants;

public interface TxConstants {
    String TX_ID_HEADER = "X-TX-ID";
    String TX_TYPE_HEADER = "X-TX-Type";
    String TX_TIMEOUT_HEADER = "X-TX-Timeout";
    String RETRY_COUNT_HEADER = "X-Retry-Count";
    String IDEMPOTENT_KEY_HEADER = "X-Idempotent-Key";

    long DEFAULT_TIMEOUT = 60000L;
    int DEFAULT_RETRY_TIMES = 3;
    long RETRY_INTERVAL = 5000L;

    int TX_ID_LENGTH = 32;
}
