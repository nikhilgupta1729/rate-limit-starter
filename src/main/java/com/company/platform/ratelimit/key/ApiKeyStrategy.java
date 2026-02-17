package com.company.platform.ratelimit.key;

import com.company.platform.ratelimit.rule.RateLimitRule;
import com.company.platform.ratelimit.rule.RequestContext;
import com.company.platform.ratelimit.rule.RulePriority;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Strategy for resolving API-based rate limit keys.
 * Key format: serviceName:API:apiPath
 * Example: kyc-service:API:/api/orders
 */
public class ApiKeyStrategy implements RateLimitKeyStrategy {
    
    private static final Logger log = LoggerFactory.getLogger(ApiKeyStrategy.class);
    private static final String KEY_SEPARATOR = ":";
    
    @Override
    public String resolveKey(RateLimitRule rule, RequestContext ctx, String serviceName) {
        String api = ctx.getApi();
        if (api == null || api.isEmpty()) {
            log.warn("API path is null or empty for API rule, using 'unknown'");
            api = "unknown";
        }
        
        String key = serviceName + KEY_SEPARATOR + RulePriority.API.name() + KEY_SEPARATOR + api;
        log.debug("Resolved API key: {}", key);
        return key;
    }
    
    @Override
    public boolean canHandle(RateLimitRule rule) {
        return rule != null && rule.getType() == RulePriority.API;
    }
}
