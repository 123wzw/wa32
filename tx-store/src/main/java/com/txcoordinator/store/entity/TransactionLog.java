package com.txcoordinator.store.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("tx_transaction_log")
public class TransactionLog {
    @TableId(type = IdType.INPUT)
    private String txId;

    private Integer transactionType;

    private Integer status;

    private String businessId;

    private String idempotentKey;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    private LocalDateTime expireTime;

    private String context;

    private Integer retryCount;

    @Version
    private Integer version;

    private String errorMsg;
}
