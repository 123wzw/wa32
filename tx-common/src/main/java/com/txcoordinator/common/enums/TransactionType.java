package com.txcoordinator.common.enums;

import lombok.Getter;

@Getter
public enum TransactionType {
    TCC(1, "TCC模式"),
    SAGA(2, "SAGA模式"),
    XA(3, "XA模式");

    private final int code;
    private final String desc;

    TransactionType(int code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    public static TransactionType of(int code) {
        for (TransactionType type : values()) {
            if (type.code == code) {
                return type;
            }
        }
        return null;
    }
}
