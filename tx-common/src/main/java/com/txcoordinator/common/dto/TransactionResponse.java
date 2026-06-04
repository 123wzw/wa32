package com.txcoordinator.common.dto;

import com.txcoordinator.common.enums.TransactionStatus;
import com.txcoordinator.common.enums.TransactionType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransactionResponse implements Serializable {
    private String txId;
    private TransactionType transactionType;
    private TransactionStatus status;
    private String businessId;
    private String idempotentKey;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private LocalDateTime expireTime;
    private Integer retryCount;
    private String errorMsg;
    private List<ParticipantResponse> participants;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ParticipantResponse implements Serializable {
        private Long id;
        private String participantId;
        private String serviceName;
        private Integer status;
        private Integer retryCount;
        private String errorMsg;
    }
}
