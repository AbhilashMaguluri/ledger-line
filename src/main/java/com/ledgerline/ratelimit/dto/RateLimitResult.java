package com.ledgerline.ratelimit.dto;

public class RateLimitResult {

    private final boolean allowed;
    private final long limit;
    private final long remaining;
    private final long resetSeconds;
    private final boolean degraded;
    private final String errorMessage;

    public RateLimitResult(boolean allowed, long limit, long remaining, long resetSeconds, boolean degraded, String errorMessage) {
        this.allowed = allowed;
        this.limit = limit;
        this.remaining = remaining;
        this.resetSeconds = resetSeconds;
        this.degraded = degraded;
        this.errorMessage = errorMessage;
    }

    public static RateLimitResult allowed(long limit, long remaining, long resetSeconds) {
        return new RateLimitResult(true, limit, remaining, resetSeconds, false, null);
    }

    public static RateLimitResult denied(long limit, long resetSeconds) {
        return new RateLimitResult(false, limit, 0, resetSeconds, false, "Rate limit exceeded. Please try again later.");
    }

    public static RateLimitResult degradedAllowed(long limit) {
        return new RateLimitResult(true, limit, limit, 0, true, null);
    }

    public static RateLimitResult failedClosed(long limit, String errorMessage) {
        return new RateLimitResult(false, limit, 0, 60, true, errorMessage);
    }

    public boolean isAllowed() {
        return allowed;
    }

    public long getLimit() {
        return limit;
    }

    public long getRemaining() {
        return remaining;
    }

    public long getResetSeconds() {
        return resetSeconds;
    }

    public boolean isDegraded() {
        return degraded;
    }

    public String getErrorMessage() {
        return errorMessage;
    }
}

