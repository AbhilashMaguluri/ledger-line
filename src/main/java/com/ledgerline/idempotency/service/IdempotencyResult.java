package com.ledgerline.idempotency.service;

import com.ledgerline.idempotency.entity.IdempotencyRecord;

public class IdempotencyResult {

    private final boolean proceed;
    private final IdempotencyRecord cachedRecord;

    private IdempotencyResult(boolean proceed, IdempotencyRecord cachedRecord) {
        this.proceed = proceed;
        this.cachedRecord = cachedRecord;
    }

    public static IdempotencyResult proceed() {
        return new IdempotencyResult(true, null);
    }

    public static IdempotencyResult cached(IdempotencyRecord record) {
        return new IdempotencyResult(false, record);
    }

    public static IdempotencyResult notApplicable() {
        return new IdempotencyResult(true, null);
    }

    public boolean isProceed() {
        return proceed;
    }

    public boolean isCached() {
        return !proceed && cachedRecord != null;
    }

    public IdempotencyRecord getCachedRecord() {
        return cachedRecord;
    }
}

