package com.txcoordinator.common.enums;

import lombok.Getter;

@Getter
public enum TransactionStatus {
    INIT(0, "初始化"),
    TRYING(1, "TRY阶段"),
    CONFIRMING(2, "CONFIRM阶段"),
    CANCELLING(3, "CANCEL阶段"),
    COMMITTING(4, "提交中"),
    ROLLING_BACK(5, "回滚中"),
    SUCCESS(10, "成功"),
    FAILED(11, "失败"),
    TIMEOUT(12, "超时");

    private final int code;
    private final String desc;

    TransactionStatus(int code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    public static TransactionStatus of(int code) {
        for (TransactionStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        return null;
    }

    public boolean isFinal() {
        return this == SUCCESS || this == FAILED || this == TIMEOUT;
    }
}
