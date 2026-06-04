package com.txcoordinator.store.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("tx_participant_log")
public class ParticipantLog {
    @TableId(type = IdType.AUTO)
    private Long id;

    private String txId;

    private String participantId;

    private String serviceName;

    private Integer status;

    private String tryUrl;

    private String confirmUrl;

    private String cancelUrl;

    private String commitUrl;

    private String rollbackUrl;

    private String compensateUrl;

    private String requestData;

    private String responseData;

    private Integer orderNum;

    private Integer retryCount;

    private LocalDateTime nextRetryTime;

    private Integer timeout;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    private String errorMsg;
}
