package com.txcoordinator.store.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("tx_recovery_log")
public class RecoveryLog {
    @TableId(type = IdType.AUTO)
    private Long id;

    private String txId;

    private Integer recoveryType;

    private Integer beforeStatus;

    private Integer afterStatus;

    private String operator;

    private LocalDateTime createTime;

    private String remark;
}
