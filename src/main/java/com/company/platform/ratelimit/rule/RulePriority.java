package com.company.platform.ratelimit.rule;

/**
 * Rule priority order for rate limit evaluation.
 * Determines which dimension to check first when multiple rules could apply.
 */
public enum RulePriority {
    /**
     * API-specific rate limits (e.g., /api/orders)
     */
    API,
    
    /**
     * Client-specific rate limits (e.g., client-123)
     */
    CLIENT,
    
    /**
     * User-specific rate limits (e.g., user-456)
     */
    USER,
    
    /**
     * IP-specific rate limits (e.g., 192.168.1.1)
     */
    IP,
    
    /**
     * Default fallback rate limit (applies to all requests)
     */
    DEFAULT
}
