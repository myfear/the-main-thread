package com.themainthread.billing;

enum Mode {
    NONE, LOCK, UNIQUE, BOTH;

    boolean usesLock() {
        return this == LOCK || this == BOTH;
    }

    boolean usesUniqueKey() {
        return this == UNIQUE || this == BOTH;
    }
}
