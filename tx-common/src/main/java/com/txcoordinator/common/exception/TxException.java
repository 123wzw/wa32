package com.txcoordinator.common.exception;

import lombok.Getter;

@Getter
public class TxException extends RuntimeException {
    private final int code;

    public TxException(int code, String message) {
        super(message);
        this.code = code;
    }

    public TxException(String message) {
        super(message);
        this.code = 500;
    }

    public TxException(String message, Throwable cause) {
        super(message, cause);
        this.code = 500;
    }
}
