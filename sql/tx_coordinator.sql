CREATE DATABASE IF NOT EXISTS tx_coordinator DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE tx_coordinator;

CREATE TABLE IF NOT EXISTS tx_transaction_log (
    tx_id VARCHAR(64) NOT NULL COMMENT '事务ID',
    transaction_type TINYINT NOT NULL COMMENT '事务类型：1-TCC, 2-SAGA, 3-XA',
    status TINYINT NOT NULL DEFAULT 0 COMMENT '事务状态：0-初始化,1-TRYING,2-CONFIRMING,3-CANCELLING,4-COMMITTING,5-ROLLING_BACK,10-成功,11-失败,12-超时',
    business_id VARCHAR(128) NOT NULL COMMENT '业务ID',
    idempotent_key VARCHAR(256) COMMENT '幂等键，用于防重复提交',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    expire_time DATETIME NOT NULL COMMENT '过期时间',
    context TEXT COMMENT '事务上下文',
    retry_count INT NOT NULL DEFAULT 0 COMMENT '重试次数',
    version INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    error_msg TEXT COMMENT '错误信息',
    PRIMARY KEY (tx_id),
    UNIQUE KEY uk_idempotent_key (idempotent_key),
    KEY idx_status_expire (status, expire_time),
    KEY idx_type_status (transaction_type, status),
    KEY idx_business_id (business_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='事务日志表';

CREATE TABLE IF NOT EXISTS tx_participant_log (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    tx_id VARCHAR(64) NOT NULL COMMENT '事务ID',
    participant_id VARCHAR(64) NOT NULL COMMENT '参与者ID',
    service_name VARCHAR(128) NOT NULL COMMENT '服务名称',
    status TINYINT NOT NULL DEFAULT 0 COMMENT '参与者状态',
    try_url VARCHAR(512) COMMENT 'Try接口URL',
    confirm_url VARCHAR(512) COMMENT 'Confirm接口URL',
    cancel_url VARCHAR(512) COMMENT 'Cancel接口URL',
    commit_url VARCHAR(512) COMMENT 'Commit接口URL',
    rollback_url VARCHAR(512) COMMENT 'Rollback接口URL',
    compensate_url VARCHAR(512) COMMENT 'Compensate接口URL',
    request_data TEXT COMMENT '请求数据',
    response_data TEXT COMMENT '响应数据',
    order_num INT NOT NULL DEFAULT 0 COMMENT '执行顺序',
    retry_count INT NOT NULL DEFAULT 0 COMMENT '重试次数',
    next_retry_time DATETIME COMMENT '下次重试时间',
    timeout INT NOT NULL DEFAULT 30 COMMENT '超时时间(秒)',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    error_msg TEXT COMMENT '错误信息',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tx_participant (tx_id, participant_id),
    KEY idx_tx_id (tx_id),
    KEY idx_status_retry (status, next_retry_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='事务参与者日志表';

CREATE TABLE IF NOT EXISTS tx_idempotent_record (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    idempotent_key VARCHAR(256) NOT NULL COMMENT '幂等键',
    tx_id VARCHAR(64) NOT NULL COMMENT '事务ID',
    request_hash VARCHAR(64) COMMENT '请求内容哈希',
    status TINYINT NOT NULL DEFAULT 0 COMMENT '状态：0-处理中,1-成功,2-失败',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    expire_time DATETIME NOT NULL COMMENT '过期时间',
    response_data TEXT COMMENT '响应数据缓存',
    PRIMARY KEY (id),
    UNIQUE KEY uk_idempotent_key (idempotent_key),
    KEY idx_expire_time (expire_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='幂等记录表';

CREATE TABLE IF NOT EXISTS tx_recovery_log (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    tx_id VARCHAR(64) NOT NULL COMMENT '事务ID',
    recovery_type TINYINT NOT NULL COMMENT '恢复类型：1-启动恢复,2-定时恢复,3-手动恢复',
    before_status TINYINT COMMENT '恢复前状态',
    after_status TINYINT COMMENT '恢复后状态',
    operator VARCHAR(64) COMMENT '操作人/机器',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    remark VARCHAR(512) COMMENT '备注',
    PRIMARY KEY (id),
    KEY idx_tx_id (tx_id),
    KEY idx_create_time (create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='事务恢复日志表';
