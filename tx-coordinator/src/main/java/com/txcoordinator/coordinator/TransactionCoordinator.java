package com.txcoordinator.coordinator;

import com.txcoordinator.common.dto.TransactionCreateRequest;
import com.txcoordinator.common.dto.TransactionResponse;
import com.txcoordinator.common.enums.TransactionType;
import com.txcoordinator.common.exception.TxException;
import com.txcoordinator.manager.TransactionManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class TransactionCoordinator {
    private final Map<String, TransactionManager> transactionManagerMap;

    public TransactionResponse createTransaction(TransactionCreateRequest request) {
        TransactionManager manager = getTransactionManager(request.getTransactionType());
        log.info("Creating transaction with type: {}", request.getTransactionType());
        return manager.createTransaction(request);
    }

    public TransactionResponse getTransaction(String txId, TransactionType type) {
        TransactionManager manager = getTransactionManager(type);
        return manager.getTransaction(txId);
    }

    public void commitTransaction(String txId, TransactionType type) {
        TransactionManager manager = getTransactionManager(type);
        manager.commit(txId);
    }

    public void rollbackTransaction(String txId, TransactionType type) {
        TransactionManager manager = getTransactionManager(type);
        manager.rollback(txId);
    }

    private TransactionManager getTransactionManager(TransactionType type) {
        String beanName = type.name().toLowerCase() + "TransactionManager";
        TransactionManager manager = transactionManagerMap.get(beanName);
        if (manager == null) {
            throw new TxException("Unsupported transaction type: " + type);
        }
        return manager;
    }
}
