package com.company.platform.ratelimit.exception;

/**
 * Exception reported to New Relic when rate limit is exceeded (429).
 */
public class RateLimitExceededException extends RuntimeException {

    private final String ruleType;
    private final long retryAfterSeconds;
    private final long remainingTokens;

    public RateLimitExceededException(String message, String ruleType, long retryAfterSeconds, long remainingTokens) {
        super(message);
        this.ruleType = ruleType;
        this.retryAfterSeconds = retryAfterSeconds;
        this.remainingTokens = remainingTokens;
    }

    public String getRuleType() {
        return ruleType;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }

    public long getRemainingTokens() {
        return remainingTokens;
    }
}
