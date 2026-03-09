package com.company.platform.ratelimit.key;

import com.company.platform.ratelimit.rule.RateLimitRule;
import com.company.platform.ratelimit.rule.RequestContext;
import com.company.platform.ratelimit.rule.RulePriority;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ApiKeyStrategy implements RateLimitKeyStrategy {

    private static final Logger log = LoggerFactory.getLogger(ApiKeyStrategy.class);

    @Override
    public boolean canHandle(RateLimitRule rule) {
        return rule != null && rule.getType() == RulePriority.API;
    }

    @Override
    public String resolveKey(RateLimitRule rule, RequestContext ctx, String serviceName) {
        String api = ctx.getApi();
        if (api == null || api.isBlank()) {
            log.warn("API path is null or empty for API rule, using 'unknown'");
            api = "unknown";
        }
        String key = serviceName + ":API:" + api.trim();
        log.debug("Resolved API key: {}", key);
        return key;
    }
}
