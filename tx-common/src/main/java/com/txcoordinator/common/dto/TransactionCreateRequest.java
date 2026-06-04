package com.txcoordinator.common.dto;

import com.txcoordinator.common.enums.TransactionType;
import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import java.io.Serializable;
import java.util.List;

@Data
public class TransactionCreateRequest implements Serializable {
    @NotNull(message = "事务类型不能为空")
    private TransactionType transactionType;

    @NotBlank(message = "业务ID不能为空")
    private String businessId;

    private String idempotentKey;

    private Long timeout;

    private List<ParticipantInfo> participants;

    @Data
    public static class ParticipantInfo implements Serializable {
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
}
