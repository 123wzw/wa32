package com.txcoordinator.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.txcoordinator.common.config.TxCoordinatorProperties;
import com.txcoordinator.store.entity.IdempotentRecord;
import com.txcoordinator.store.mapper.IdempotentRecordMapper;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.Base64;

@Slf4j
@Service
@RequiredArgsConstructor
public class IdempotentService {

    private final IdempotentRecordMapper idempotentRecordMapper;
    private final TxCoordinatorProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @SneakyThrows
    public String generateRequestHash(Object request) {
        String json = objectMapper.writeValueAsString(request);
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(json.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(hash);
    }

    @Transactional(rollbackFor = Exception.class)
    public IdempotentCheckResult checkAndRecord(String idempotentKey, Object request, String txId) {
        if (!properties.getIdempotent().isEnabled()) {
            return IdempotentCheckResult.pass();
        }

        if (idempotentKey == null || idempotentKey.isEmpty()) {
            return IdempotentCheckResult.pass();
        }

        String requestHash = generateRequestHash(request);

        IdempotentRecord existing = idempotentRecordMapper.selectOne(
            new LambdaQueryWrapper<IdempotentRecord>()
                .eq(IdempotentRecord::getIdempotentKey, idempotentKey)
        );

        if (existing != null) {
            if (existing.getStatus() == 1) {
                log.info("幂等请求已成功处理: {}", idempotentKey);
                return IdempotentCheckResult.duplicateSuccess(existing.getResponseData());
            } else if (existing.getStatus() == 0) {
                log.warn("幂等请求处理中: {}", idempotentKey);
                return IdempotentCheckResult.processing();
            } else {
                log.info("幂等请求之前失败，重新处理: {}", idempotentKey);
                existing.setStatus(0);
                existing.setTxId(txId);
                existing.setRequestHash(requestHash);
                idempotentRecordMapper.updateById(existing);
                return IdempotentCheckResult.pass();
            }
        }

        IdempotentRecord record = new IdempotentRecord();
        record.setIdempotentKey(idempotentKey);
        record.setTxId(txId);
        record.setRequestHash(requestHash);
        record.setStatus(0);
        record.setCreateTime(LocalDateTime.now());
        record.setExpireTime(LocalDateTime.now().plusHours(properties.getIdempotent().getExpireHours()));

        try {
            idempotentRecordMapper.insert(record);
            return IdempotentCheckResult.pass();
        } catch (Exception e) {
            log.warn("幂等记录插入冲突，可能重复请求: {}", idempotentKey);
            existing = idempotentRecordMapper.selectOne(
                new LambdaQueryWrapper<IdempotentRecord>()
                    .eq(IdempotentRecord::getIdempotentKey, idempotentKey)
            );
            if (existing != null && existing.getStatus() == 1) {
                return IdempotentCheckResult.duplicateSuccess(existing.getResponseData());
            }
            return IdempotentCheckResult.processing();
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void markSuccess(String idempotentKey, Object response) {
        if (!properties.getIdempotent().isEnabled() || idempotentKey == null) {
            return;
        }

        try {
            IdempotentRecord record = idempotentRecordMapper.selectOne(
                new LambdaQueryWrapper<IdempotentRecord>()
                    .eq(IdempotentRecord::getIdempotentKey, idempotentKey)
            );
            if (record != null) {
                record.setStatus(1);
                record.setResponseData(objectMapper.writeValueAsString(response));
                idempotentRecordMapper.updateById(record);
            }
        } catch (Exception e) {
            log.error("标记幂等成功失败: {}", idempotentKey, e);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void markFailed(String idempotentKey, String errorMsg) {
        if (!properties.getIdempotent().isEnabled() || idempotentKey == null) {
            return;
        }

        try {
            IdempotentRecord record = idempotentRecordMapper.selectOne(
                new LambdaQueryWrapper<IdempotentRecord>()
                    .eq(IdempotentRecord::getIdempotentKey, idempotentKey)
            );
            if (record != null) {
                record.setStatus(2);
                record.setResponseData(errorMsg);
                idempotentRecordMapper.updateById(record);
            }
        } catch (Exception e) {
            log.error("标记幂等失败错误: {}", idempotentKey, e);
        }
    }

    @Data
    @AllArgsConstructor
    public static class IdempotentCheckResult {
        private boolean pass;
        private boolean duplicate;
        private boolean processing;
        private String cachedResponse;

        public static IdempotentCheckResult pass() {
            return new IdempotentCheckResult(true, false, false, null);
        }

        public static IdempotentCheckResult duplicateSuccess(String cachedResponse) {
            return new IdempotentCheckResult(false, true, false, cachedResponse);
        }

        public static IdempotentCheckResult processing() {
            return new IdempotentCheckResult(false, false, true, null);
        }
    }
}
