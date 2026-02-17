package com.company.platform.ratelimit.key;

import com.company.platform.ratelimit.rule.RateLimitRule;
import com.company.platform.ratelimit.rule.RequestContext;
import com.company.platform.ratelimit.rule.RulePriority;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Strategy for resolving default rate limit keys.
 * 
 * Key format: serviceName:DEFAULT:all
 * Example: kyc-service:DEFAULT:all
 */
public class DefaultKeyStrategy implements RateLimitKeyStrategy {
    
    private static final Logger log = LoggerFactory.getLogger(DefaultKeyStrategy.class);
    private static final String KEY_SEPARATOR = ":";
    
    @Override
    public String resolveKey(RateLimitRule rule, RequestContext ctx, String serviceName) {
        String key = serviceName + KEY_SEPARATOR + RulePriority.DEFAULT.name() + KEY_SEPARATOR + "all";
        log.debug("Resolved DEFAULT key: {}", key);
        return key;
    }
    
    @Override
    public boolean canHandle(RateLimitRule rule) {
        return rule != null && rule.getType() == RulePriority.DEFAULT;
    }
}
