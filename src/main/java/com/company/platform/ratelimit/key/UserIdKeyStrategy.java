package com.company.platform.ratelimit.key;

import com.company.platform.ratelimit.rule.RateLimitRule;
import com.company.platform.ratelimit.rule.RequestContext;
import com.company.platform.ratelimit.rule.RulePriority;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class UserIdKeyStrategy implements RateLimitKeyStrategy {

    private static final Logger log = LoggerFactory.getLogger(UserIdKeyStrategy.class);

    @Override
    public boolean canHandle(RateLimitRule rule) {
        return rule != null && rule.getType() == RulePriority.USER;
    }

    @Override
    public String resolveKey(RateLimitRule rule, RequestContext ctx, String serviceName) {
        String userId = ctx.getUserId();
        if (userId == null || userId.isBlank()) {
            log.warn("UserId is null or empty for USER rule, using 'unknown'");
            userId = "unknown";
        }
        String key = serviceName + ":USER:" + userId.trim();
        log.debug("Resolved USER key: {}", key);
        return key;
    }
}
