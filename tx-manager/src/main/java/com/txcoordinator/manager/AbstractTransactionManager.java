package com.txcoordinator.manager;

import com.alibaba.fastjson.JSON;
import com.txcoordinator.common.config.TxCoordinatorProperties;
import com.txcoordinator.common.constants.TxConstants;
import com.txcoordinator.common.dto.TransactionCreateRequest;
import com.txcoordinator.common.dto.TransactionResponse;
import com.txcoordinator.common.enums.ParticipantStatus;
import com.txcoordinator.common.enums.TransactionStatus;
import com.txcoordinator.common.enums.TransactionType;
import com.txcoordinator.common.exception.TxException;
import com.txcoordinator.common.utils.TxIdGenerator;
import com.txcoordinator.store.entity.ParticipantLog;
import com.txcoordinator.store.entity.TransactionLog;
import com.txcoordinator.store.service.TransactionStoreService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@RequiredArgsConstructor
public abstract class AbstractTransactionManager implements TransactionManager {
    protected final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(getClass());
    protected final TransactionStoreService storeService;
    protected final TxCoordinatorProperties properties;

    private final RestTemplate restTemplate = createRestTemplate();
    private final Map<String, RestTemplate> timeoutTemplateMap = new ConcurrentHashMap<>();

    private RestTemplate createRestTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(30000);
        return new RestTemplate(factory);
    }

    private RestTemplate getRestTemplate(int timeoutSeconds) {
        return timeoutTemplateMap.computeIfAbsent(String.valueOf(timeoutSeconds), k -> {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(5000);
            factory.setReadTimeout(timeoutSeconds * 1000);
            return new RestTemplate(factory);
        });
    }

    @Override
    public TransactionResponse createTransaction(TransactionCreateRequest request) {
        String txId = TxIdGenerator.generate();
        LocalDateTime now = LocalDateTime.now();
        long timeout = request.getTimeout() != null ? request.getTimeout() : properties.getTimeout().getDefaultTimeoutSeconds();

        TransactionLog transactionLog = new TransactionLog();
        transactionLog.setTxId(txId);
        transactionLog.setTransactionType(getTransactionType().getCode());
        transactionLog.setStatus(TransactionStatus.INIT.getCode());
        transactionLog.setBusinessId(request.getBusinessId());
        transactionLog.setIdempotentKey(request.getIdempotentKey());
        transactionLog.setCreateTime(now);
        transactionLog.setUpdateTime(now);
        transactionLog.setExpireTime(now.plusSeconds(timeout));
        transactionLog.setRetryCount(0);
        transactionLog.setVersion(0);

        List<ParticipantLog> participants = new ArrayList<>();
        if (request.getParticipants() != null) {
            int order = 1;
            for (TransactionCreateRequest.ParticipantInfo p : request.getParticipants()) {
                ParticipantLog participant = new ParticipantLog();
                participant.setTxId(txId);
                participant.setParticipantId(p.getParticipantId() != null ? p.getParticipantId() : TxIdGenerator.generate());
                participant.setServiceName(p.getServiceName());
                participant.setStatus(ParticipantStatus.INIT.getCode());
                participant.setTryUrl(p.getTryUrl());
                participant.setConfirmUrl(p.getConfirmUrl());
                participant.setCancelUrl(p.getCancelUrl());
                participant.setCommitUrl(p.getCommitUrl());
                participant.setRollbackUrl(p.getRollbackUrl());
                participant.setCompensateUrl(p.getCompensateUrl());
                participant.setRequestData(p.getRequestData());
                participant.setOrderNum(p.getOrder() != null ? p.getOrder() : order++);
                participant.setRetryCount(0);
                participant.setTimeout(p.getTimeout() != null ? p.getTimeout() : 30);
                participant.setCreateTime(now);
                participant.setUpdateTime(now);
                participants.add(participant);
            }
        }

        storeService.createTransaction(transactionLog, participants);
        log.info("Created transaction: txId={}, type={}, businessId={}", txId, getTransactionType(), request.getBusinessId());

        return doProcessTransaction(txId, transactionLog, participants);
    }

    protected abstract TransactionResponse doProcessTransaction(String txId, TransactionLog transactionLog, List<ParticipantLog> participants);

    @Override
    public TransactionResponse getTransaction(String txId) {
        TransactionLog transactionLog = storeService.getTransaction(txId);
        if (transactionLog == null) {
            throw new TxException("Transaction not found: " + txId);
        }
        List<ParticipantLog> participants = storeService.getParticipants(txId);

        return TransactionResponse.builder()
                .txId(transactionLog.getTxId())
                .transactionType(TransactionType.of(transactionLog.getTransactionType()))
                .status(TransactionStatus.of(transactionLog.getStatus()))
                .businessId(transactionLog.getBusinessId())
                .idempotentKey(transactionLog.getIdempotentKey())
                .createTime(transactionLog.getCreateTime())
                .updateTime(transactionLog.getUpdateTime())
                .expireTime(transactionLog.getExpireTime())
                .retryCount(transactionLog.getRetryCount())
                .errorMsg(transactionLog.getErrorMsg())
                .participants(participants.stream().map(p ->
                        TransactionResponse.ParticipantResponse.builder()
                                .id(p.getId())
                                .participantId(p.getParticipantId())
                                .serviceName(p.getServiceName())
                                .status(p.getStatus())
                                .retryCount(p.getRetryCount())
                                .errorMsg(p.getErrorMsg())
                                .build()
                ).collect(Collectors.toList()))
                .build();
    }

    protected String callParticipant(String url, String txId, String requestData) {
        return callParticipantWithRetry(url, txId, requestData, properties.getRetry().getMaxRetryCount());
    }

    protected String callParticipantWithRetry(String url, String txId, String requestData, int maxRetries) {
        return callParticipantWithTimeout(url, txId, requestData, maxRetries, 30);
    }

    protected String callParticipantWithTimeout(String url, String txId, String requestData, int maxRetries, int timeoutSeconds) {
        Exception lastException = null;
        int retryCount = 0;

        while (retryCount <= maxRetries) {
            try {
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                headers.set(TxConstants.TX_ID_HEADER, txId);
                headers.set(TxConstants.RETRY_COUNT_HEADER, String.valueOf(retryCount));

                HttpEntity<String> entity = new HttpEntity<>(requestData, headers);
                RestTemplate template = timeoutSeconds == 30 ? restTemplate : getRestTemplate(timeoutSeconds);
                String response = template.postForObject(url, entity, String.class);

                if (retryCount > 0) {
                    log.info("Call participant success on retry {}: url={}, txId={}", retryCount, url, txId);
                }
                return response;
            } catch (Exception e) {
                lastException = e;
                retryCount++;

                if (retryCount <= maxRetries) {
                    long sleepTime = calculateRetryInterval(retryCount);
                    log.warn("Call participant failed (retry {}/{}), will retry after {}ms: url={}, txId={}, error={}",
                            retryCount, maxRetries, sleepTime, url, txId, e.getMessage());
                    try {
                        Thread.sleep(sleepTime);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }

        log.error("Call participant failed after {} retries: url={}, txId={}", maxRetries, url, txId, lastException);
        throw new TxException("Call participant failed after retries: " + lastException.getMessage(), lastException);
    }

    protected long calculateRetryInterval(int retryCount) {
        TxCoordinatorProperties.RetryConfig retryConfig = properties.getRetry();
        long interval = retryConfig.getRetryIntervalSeconds() * 1000L;
        for (int i = 1; i < retryCount; i++) {
            interval = Math.min(interval * retryConfig.getRetryBackoffMultiplier(),
                    retryConfig.getMaxRetryIntervalSeconds() * 1000L);
        }
        return interval;
    }

    protected boolean shouldRetry(ParticipantLog participant) {
        return participant.getRetryCount() < properties.getRetry().getMaxRetryCount();
    }

    protected boolean isTransactionExpired(TransactionLog transactionLog) {
        return LocalDateTime.now().isAfter(transactionLog.getExpireTime());
    }
}
