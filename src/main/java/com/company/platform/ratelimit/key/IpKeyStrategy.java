package com.company.platform.ratelimit.key;

import com.company.platform.ratelimit.rule.RateLimitRule;
import com.company.platform.ratelimit.rule.RequestContext;
import com.company.platform.ratelimit.rule.RulePriority;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class IpKeyStrategy implements RateLimitKeyStrategy {

    private static final Logger log = LoggerFactory.getLogger(IpKeyStrategy.class);

    @Override
    public boolean canHandle(RateLimitRule rule) {
        return rule != null && rule.getType() == RulePriority.IP;
    }

    @Override
    public String resolveKey(RateLimitRule rule, RequestContext ctx, String serviceName) {
        String ip = ctx.getIp();
        if (ip == null || ip.isBlank()) {
            log.warn("IP address is null or empty for IP rule, using 'unknown'");
            ip = "unknown";
        }
        String key = serviceName + ":IP:" + ip.trim();
        log.debug("Resolved IP key: {}", key);
        return key;
    }
}
