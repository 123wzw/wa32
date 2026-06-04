package com.txcoordinator.common.enums;

import lombok.Getter;

@Getter
public enum ParticipantStatus {
    INIT(0, "初始化"),
    TRY_SUCCESS(1, "Try成功"),
    TRY_FAILED(2, "Try失败"),
    CONFIRM_SUCCESS(3, "Confirm成功"),
    CONFIRM_FAILED(4, "Confirm失败"),
    CANCEL_SUCCESS(5, "Cancel成功"),
    CANCEL_FAILED(6, "Cancel失败"),
    COMMIT_SUCCESS(7, "Commit成功"),
    COMMIT_FAILED(8, "Commit失败"),
    ROLLBACK_SUCCESS(9, "Rollback成功"),
    ROLLBACK_FAILED(10, "Rollback失败"),
    FAILED(11, "最终失败(超过最大重试次数)");

    private final int code;
    private final String desc;

    ParticipantStatus(int code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    public static ParticipantStatus of(int code) {
        for (ParticipantStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        return null;
    }
}
