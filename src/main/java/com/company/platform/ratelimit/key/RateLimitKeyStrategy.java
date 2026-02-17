package com.company.platform.ratelimit.key;

import com.company.platform.ratelimit.rule.RateLimitRule;
import com.company.platform.ratelimit.rule.RequestContext;

/**
 * Strategy interface for resolving rate limit keys.
 * 
 * Different implementations can provide different key resolution strategies
 * based on the rule type (API, CLIENT, USER, IP, etc.).
 */
public interface RateLimitKeyStrategy {
    
    /**
     * Resolves the Redis key for the given rule and request context.
     * 
     * @param rule the rate limit rule
     * @param ctx the request context
     * @param serviceName the service name
     * @return the Redis key in format: serviceName:ruleType:identifier
     */
    String resolveKey(RateLimitRule rule, RequestContext ctx, String serviceName);
    
    /**
     * Checks if this strategy can handle the given rule.
     * 
     * @param rule the rate limit rule
     * @return true if this strategy can handle the rule
     */
    boolean canHandle(RateLimitRule rule);
}
