package com.txcoordinator.common.utils;

import java.util.UUID;

public class TxIdGenerator {
    public static String generate() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    public static String generate(String prefix) {
        return prefix + "_" + generate();
    }
}
