package com.txcoordinator.sdk;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.TypeReference;
import com.txcoordinator.common.dto.TransactionCreateRequest;
import com.txcoordinator.common.dto.TransactionResponse;
import lombok.Builder;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.TimeUnit;

@lombok.extern.slf4j.Slf4j
public class TxCoordinatorClient {

    private static final MediaType JSON_MEDIA = MediaType.parse("application/json; charset=utf-8");

    private final String baseUrl;
    private final OkHttpClient httpClient;
    private final String apiKey;
    private final String serviceName;

    public TxCoordinatorClient(String baseUrl, String serviceName) {
        this(builder().baseUrl(baseUrl).serviceName(serviceName));
    }

    private TxCoordinatorClient(Builder builder) {
        this.baseUrl = builder.baseUrl;
        this.serviceName = builder.serviceName;
        this.apiKey = builder.apiKey;
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(builder.connectTimeout, TimeUnit.SECONDS)
                .readTimeout(builder.readTimeout, TimeUnit.SECONDS)
                .writeTimeout(builder.writeTimeout, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build();
    }

    public static Builder builder() {
        return new Builder();
    }

    public TransactionResponse createTccTransaction(String businessId, String idempotentKey,
                                                    List<ParticipantInfo> participants) {
        return createTransaction(businessId, idempotentKey, "TCC", participants, 60L);
    }

    public TransactionResponse createSagaTransaction(String businessId, String idempotentKey,
                                                     List<ParticipantInfo> participants) {
        return createTransaction(businessId, idempotentKey, "SAGA", participants, 60L);
    }

    public TransactionResponse createXaTransaction(String businessId, String idempotentKey,
                                                   List<ParticipantInfo> participants) {
        return createTransaction(businessId, idempotentKey, "XA", participants, 60L);
    }

    public TransactionResponse createTransaction(String businessId, String idempotentKey, String transactionType,
                                                 List<ParticipantInfo> participants, Long timeout) {
        TransactionCreateRequest request = new TransactionCreateRequest();
        request.setTransactionType(com.txcoordinator.common.enums.TransactionType.valueOf(transactionType));
        request.setBusinessId(businessId);
        request.setIdempotentKey(idempotentKey);
        request.setTimeout(timeout);

        List<TransactionCreateRequest.ParticipantInfo> participantList = new ArrayList<>();
        if (participants != null) {
            int order = 1;
            for (ParticipantInfo p : participants) {
                TransactionCreateRequest.ParticipantInfo pi = new TransactionCreateRequest.ParticipantInfo();
                pi.setParticipantId(p.getParticipantId());
                pi.setServiceName(p.getServiceName());
                pi.setTryUrl(p.getTryUrl());
                pi.setConfirmUrl(p.getConfirmUrl());
                pi.setCancelUrl(p.getCancelUrl());
                pi.setCommitUrl(p.getCommitUrl());
                pi.setRollbackUrl(p.getRollbackUrl());
                pi.setCompensateUrl(p.getCompensateUrl());
                pi.setRequestData(p.getRequestData());
                pi.setOrder(p.getOrder() != null ? p.getOrder() : order++);
                pi.setTimeout(p.getTimeout());
                participantList.add(pi);
            }
        }
        request.setParticipants(participantList);

        return executePost("/api/v1/transactions", request, new TypeReference<TransactionResponse>() {});
    }

    public TransactionResponse getTransaction(String txId) {
        return executeGet("/api/v1/transactions/" + txId, new TypeReference<TransactionResponse>() {});
    }

    public void commitTransaction(String txId) {
        executePost("/api/v1/transactions/" + txId + "/commit", null, new TypeReference<Void>() {});
    }

    public void rollbackTransaction(String txId) {
        executePost("/api/v1/transactions/" + txId + "/rollback", null, new TypeReference<Void>() {});
    }

    public Map<String, Object> manualCommit(String txId, String operator, String remark) {
        Map<String, Object> body = new HashMap<>();
        body.put("operator", operator);
        body.put("remark", remark);
        return executePost("/api/v1/monitor/transactions/" + txId + "/commit", body,
                new TypeReference<Map<String, Object>>() {});
    }

    public Map<String, Object> manualRollback(String txId, String operator, String remark) {
        Map<String, Object> body = new HashMap<>();
        body.put("operator", operator);
        body.put("remark", remark);
        return executePost("/api/v1/monitor/transactions/" + txId + "/rollback", body,
                new TypeReference<Map<String, Object>>() {});
    }

    public Map<String, Object> manualRetry(String txId, String operator, String remark) {
        Map<String, Object> body = new HashMap<>();
        body.put("operator", operator);
        body.put("remark", remark);
        return executePost("/api/v1/monitor/transactions/" + txId + "/retry", body,
                new TypeReference<Map<String, Object>>() {});
    }

    public Map<String, Object> getDashboard() {
        return executeGet("/api/v1/monitor/dashboard", new TypeReference<Map<String, Object>>() {});
    }

    public List<Map<String, Object>> getActiveAlerts() {
        return executeGet("/api/v1/monitor/alerts/active", new TypeReference<List<Map<String, Object>>>() {});
    }

    public List<Map<String, Object>> getClusterNodes() {
        return executeGet("/api/v1/monitor/cluster/nodes", new TypeReference<List<Map<String, Object>>>() {});
    }

    public Map<String, Object> getTrace(String traceId) {
        return executeGet("/api/v1/monitor/trace/" + traceId, new TypeReference<Map<String, Object>>() {});
    }

    public Map<String, Object> healthCheck() {
        return executeGet("/api/v1/monitor/health", new TypeReference<Map<String, Object>>() {});
    }

    private <T> T executeGet(String path, TypeReference<T> type) {
        Request request = buildRequest(path).get().build();
        return execute(request, type);
    }

    private <T> T executePost(String path, Object body, TypeReference<T> type) {
        RequestBody requestBody = body != null
                ? RequestBody.create(JSON.toJSONString(body), JSON_MEDIA)
                : RequestBody.create(new byte[0]);
        Request request = buildRequest(path).post(requestBody).build();
        return execute(request, type);
    }

    private Request.Builder buildRequest(String path) {
        Request.Builder builder = new Request.Builder()
                .url(baseUrl + path)
                .addHeader("Content-Type", "application/json")
                .addHeader("X-Service-Name", serviceName)
                .addHeader("X-Trace-Id", UUID.randomUUID().toString().replace("-", ""));

        if (apiKey != null && !apiKey.isEmpty()) {
            builder.addHeader("X-API-Key", apiKey);
        }
        return builder;
    }

    private <T> T execute(Request request, TypeReference<T> type) {
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                String errorBody = response.body() != null ? response.body().string() : "Unknown error";
                throw new RuntimeException("Request failed: " + response.code() + ", " + errorBody);
            }

            if (type.getType().equals(Void.class)) {
                return null;
            }

            ResponseBody body = response.body();
            if (body == null) {
                return null;
            }

            String responseStr = body.string();
            log.debug("API Response: {}", responseStr);
            return JSON.parseObject(responseStr, type);
        } catch (IOException e) {
            log.error("Request error: {}", request.url(), e);
            throw new RuntimeException("Request error: " + e.getMessage(), e);
        }
    }

    public void close() {
        if (httpClient != null) {
            httpClient.dispatcher().executorService().shutdown();
            httpClient.connectionPool().evictAll();
        }
    }

    @Data
    @lombok.Builder
    public static class ParticipantInfo {
        private String participantId;
        private String serviceName;
        private String tryUrl;
        private String confirmUrl;
        private String cancelUrl;
        private String commitUrl;
        private String rollbackUrl;
        private String compensateUrl;
        private String requestData;
        private Integer order;
        private Integer timeout;
    }

    public static class Builder {
        private String baseUrl = "http://localhost:8080";
        private String serviceName = "unknown";
        private String apiKey;
        private int connectTimeout = 10;
        private int readTimeout = 30;
        private int writeTimeout = 30;

        public Builder baseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
            return this;
        }

        public Builder serviceName(String serviceName) {
            this.serviceName = serviceName;
            return this;
        }

        public Builder apiKey(String apiKey) {
            this.apiKey = apiKey;
            return this;
        }

        public Builder connectTimeout(int seconds) {
            this.connectTimeout = seconds;
            return this;
        }

        public Builder readTimeout(int seconds) {
            this.readTimeout = seconds;
            return this;
        }

        public Builder writeTimeout(int seconds) {
            this.writeTimeout = seconds;
            return this;
        }

        public TxCoordinatorClient build() {
            return new TxCoordinatorClient(this);
        }
    }
}
