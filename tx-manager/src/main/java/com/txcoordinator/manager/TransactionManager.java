package com.txcoordinator.manager;

import com.txcoordinator.common.dto.TransactionCreateRequest;
import com.txcoordinator.common.dto.TransactionResponse;
import com.txcoordinator.common.enums.TransactionStatus;
import com.txcoordinator.common.enums.TransactionType;

public interface TransactionManager {
    TransactionResponse createTransaction(TransactionCreateRequest request);

    TransactionResponse getTransaction(String txId);

    void commit(String txId);

    void rollback(String txId);

    TransactionType getTransactionType();
}
