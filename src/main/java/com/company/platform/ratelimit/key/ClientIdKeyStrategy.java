package com.company.platform.ratelimit.key;

import com.company.platform.ratelimit.rule.RateLimitRule;
import com.company.platform.ratelimit.rule.RequestContext;
import com.company.platform.ratelimit.rule.RulePriority;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ClientIdKeyStrategy implements RateLimitKeyStrategy {

    private static final Logger log = LoggerFactory.getLogger(ClientIdKeyStrategy.class);

    @Override
    public boolean canHandle(RateLimitRule rule) {
        return rule != null && rule.getType() == RulePriority.CLIENT;
    }

    @Override
    public String resolveKey(RateLimitRule rule, RequestContext ctx, String serviceName) {
        String clientId = ctx.getClientId();
        if (clientId == null || clientId.isBlank()) {
            log.warn("ClientId is null or empty for CLIENT rule, using 'unknown'");
            clientId = "unknown";
        }
        String key = serviceName + ":CLIENT:" + clientId.trim();
        log.debug("Resolved CLIENT key: {}", key);
        return key;
    }
}
