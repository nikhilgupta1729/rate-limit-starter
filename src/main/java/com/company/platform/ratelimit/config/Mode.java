package com.company.platform.ratelimit.config;

/**
 * Rate limiting mode.
 */
public enum Mode {
    /**
     * Enforce rate limits - block requests exceeding limits.
     */
    ENFORCE,
    
    /**
     * Monitor mode - log rate limit violations without blocking.
     */
    MONITOR
}
