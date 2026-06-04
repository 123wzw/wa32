package com.txcoordinator.store.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("tx_idempotent_record")
public class IdempotentRecord {
    @TableId(type = IdType.AUTO)
    private Long id;

    private String idempotentKey;

    private String txId;

    private String requestHash;

    private Integer status;

    private LocalDateTime createTime;

    private LocalDateTime expireTime;

    private String responseData;
}
