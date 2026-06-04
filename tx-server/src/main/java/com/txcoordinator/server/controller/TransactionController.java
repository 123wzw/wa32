package com.txcoordinator.server.controller;

import com.alibaba.fastjson.JSON;
import com.txcoordinator.common.config.TxCoordinatorProperties;
import com.txcoordinator.common.dto.TransactionCreateRequest;
import com.txcoordinator.common.dto.TransactionResponse;
import com.txcoordinator.common.enums.TransactionType;
import com.txcoordinator.coordinator.TransactionCoordinator;
import com.txcoordinator.server.service.IdempotentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/transactions")
@RequiredArgsConstructor
public class TransactionController {
    private final TransactionCoordinator transactionCoordinator;
    private final IdempotentService idempotentService;
    private final TxCoordinatorProperties properties;

    @PostMapping
    public ResponseEntity<?> createTransaction(
            @RequestHeader(value = "X-Idempotent-Key", required = false) String idempotentKey,
            @Valid @RequestBody TransactionCreateRequest request) {
        if (request.getIdempotentKey() == null && idempotentKey != null) {
            request.setIdempotentKey(idempotentKey);
        }

        String txId = "temp-" + System.currentTimeMillis();
        IdempotentService.IdempotentCheckResult checkResult = idempotentService.checkAndRecord(
                request.getIdempotentKey(), request, txId);

        if (checkResult.isDuplicate()) {
            log.info("Duplicate request detected, returning cached response: {}", request.getIdempotentKey());
            TransactionResponse cachedResponse = JSON.parseObject(checkResult.getCachedResponse(), TransactionResponse.class);
            return ResponseEntity.ok(cachedResponse);
        }

        if (checkResult.isProcessing()) {
            Map<String, Object> result = new HashMap<>();
            result.put("success", false);
            result.put("message", "Request is being processed, please try again later");
            result.put("code", "PROCESSING");
            return ResponseEntity.status(HttpStatus.CONFLICT).body(result);
        }

        try {
            TransactionResponse response = transactionCoordinator.createTransaction(request);
            idempotentService.markSuccess(request.getIdempotentKey(), response);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            idempotentService.markFailed(request.getIdempotentKey(), e.getMessage());
            throw e;
        }
    }

    @GetMapping("/{txId}")
    public ResponseEntity<TransactionResponse> getTransaction(
            @PathVariable String txId,
            @RequestParam TransactionType type) {
        TransactionResponse response = transactionCoordinator.getTransaction(txId, type);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{txId}/commit")
    public ResponseEntity<Map<String, Object>> commitTransaction(
            @PathVariable String txId,
            @RequestParam TransactionType type) {
        transactionCoordinator.commitTransaction(txId, type);
        Map<String, Object> result = new HashMap<>();
        result.put("success", true);
        result.put("txId", txId);
        result.put("message", "Transaction committed successfully");
        return ResponseEntity.ok(result);
    }

    @PostMapping("/{txId}/rollback")
    public ResponseEntity<Map<String, Object>> rollbackTransaction(
            @PathVariable String txId,
            @RequestParam TransactionType type) {
        transactionCoordinator.rollbackTransaction(txId, type);
        Map<String, Object> result = new HashMap<>();
        result.put("success", true);
        result.put("txId", txId);
        result.put("message", "Transaction rolled back successfully");
        return ResponseEntity.ok(result);
    }
}
