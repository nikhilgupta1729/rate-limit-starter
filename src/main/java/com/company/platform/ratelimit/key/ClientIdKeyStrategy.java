package com.company.platform.ratelimit.key;

import com.company.platform.ratelimit.rule.RateLimitRule;
import com.company.platform.ratelimit.rule.RequestContext;
import com.company.platform.ratelimit.rule.RulePriority;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Strategy for resolving client-based rate limit keys.
 * Key format: serviceName:CLIENT:clientId
 * Example: kyc-service:CLIENT:premium-client
 */
public class ClientIdKeyStrategy implements RateLimitKeyStrategy {
    
    private static final Logger log = LoggerFactory.getLogger(ClientIdKeyStrategy.class);
    private static final String KEY_SEPARATOR = ":";
    
    @Override
    public String resolveKey(RateLimitRule rule, RequestContext ctx, String serviceName) {
        String clientId = ctx.getClientId();
        if (clientId == null || clientId.isEmpty()) {
            log.warn("ClientId is null or empty for CLIENT rule, using 'unknown'");
            clientId = "unknown";
        }
        
        String key = serviceName + KEY_SEPARATOR + RulePriority.CLIENT.name() + KEY_SEPARATOR + clientId;
        log.debug("Resolved CLIENT key: {}", key);
        return key;
    }
    
    @Override
    public boolean canHandle(RateLimitRule rule) {
        return rule != null && rule.getType() == RulePriority.CLIENT;
    }
}
