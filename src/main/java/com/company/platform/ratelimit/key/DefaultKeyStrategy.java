package com.company.platform.ratelimit.key;

import com.company.platform.ratelimit.rule.RateLimitRule;
import com.company.platform.ratelimit.rule.RequestContext;
import com.company.platform.ratelimit.rule.RulePriority;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DefaultKeyStrategy implements RateLimitKeyStrategy {

    private static final Logger log = LoggerFactory.getLogger(DefaultKeyStrategy.class);

    @Override
    public boolean canHandle(RateLimitRule rule) {
        return rule != null && rule.getType() == RulePriority.DEFAULT;
    }

    @Override
    public String resolveKey(RateLimitRule rule, RequestContext ctx, String serviceName) {
        String key = serviceName + ":DEFAULT:all";
        log.debug("Resolved DEFAULT key: {}", key);
        return key;
    }
}
