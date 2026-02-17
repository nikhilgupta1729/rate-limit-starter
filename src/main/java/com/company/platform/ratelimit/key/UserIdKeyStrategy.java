package com.company.platform.ratelimit.key;

import com.company.platform.ratelimit.rule.RateLimitRule;
import com.company.platform.ratelimit.rule.RequestContext;
import com.company.platform.ratelimit.rule.RulePriority;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Strategy for resolving user-based rate limit keys.
 * Key format: serviceName:USER:userId
 * Example: kyc-service:USER:user123
 */
public class UserIdKeyStrategy implements RateLimitKeyStrategy {
    
    private static final Logger log = LoggerFactory.getLogger(UserIdKeyStrategy.class);
    private static final String KEY_SEPARATOR = ":";
    
    @Override
    public String resolveKey(RateLimitRule rule, RequestContext ctx, String serviceName) {
        String userId = ctx.getUserId();
        if (userId == null || userId.isEmpty()) {
            log.warn("UserId is null or empty for USER rule, using 'unknown'");
            userId = "unknown";
        }
        
        String key = serviceName + KEY_SEPARATOR + RulePriority.USER.name() + KEY_SEPARATOR + userId;
        log.debug("Resolved USER key: {}", key);
        return key;
    }
    
    @Override
    public boolean canHandle(RateLimitRule rule) {
        return rule != null && rule.getType() == RulePriority.USER;
    }
}
