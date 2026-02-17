package com.company.platform.ratelimit.exception;

/**
 * Exception thrown when a rate limit is exceeded.
 * 
 * This exception is used to signal that a request has exceeded its rate limit
 * and should be rejected with HTTP 429 (Too Many Requests).
 */
public class RateLimitExceededException extends RuntimeException {
    
    private final String ruleType;
    private final long retryAfterSeconds;
    private final long remainingTokens;
    
    /**
     * Creates a new RateLimitExceededException.
     * 
     * @param message the error message
     * @param ruleType the type of rule that was exceeded (API, CLIENT, USER, IP, DEFAULT)
     * @param retryAfterSeconds seconds to wait before retrying
     * @param remainingTokens remaining tokens in the bucket
     */
    public RateLimitExceededException(String message, String ruleType, long retryAfterSeconds, long remainingTokens) {
        super(message);
        this.ruleType = ruleType;
        this.retryAfterSeconds = retryAfterSeconds;
        this.remainingTokens = remainingTokens;
    }
    
    /**
     * Creates a new RateLimitExceededException with default message.
     * 
     * @param ruleType the type of rule that was exceeded
     * @param retryAfterSeconds seconds to wait before retrying
     */
    public RateLimitExceededException(String ruleType, long retryAfterSeconds) {
        super("Rate limit exceeded. Please retry after " + retryAfterSeconds + " seconds.");
        this.ruleType = ruleType;
        this.retryAfterSeconds = retryAfterSeconds;
        this.remainingTokens = 0;
    }
    
    /**
     * Gets the rule type that was exceeded.
     * 
     * @return the rule type (API, CLIENT, USER, IP, DEFAULT)
     */
    public String getRuleType() {
        return ruleType;
    }
    
    /**
     * Gets the number of seconds to wait before retrying.
     * 
     * @return retry after seconds
     */
    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
    
    /**
     * Gets the remaining tokens in the bucket.
     * 
     * @return remaining tokens (usually 0 when rate limit is exceeded)
     */
    public long getRemainingTokens() {
        return remainingTokens;
    }
}
