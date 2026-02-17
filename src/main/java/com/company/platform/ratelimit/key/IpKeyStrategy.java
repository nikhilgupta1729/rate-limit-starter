package com.company.platform.ratelimit.key;

import com.company.platform.ratelimit.rule.RateLimitRule;
import com.company.platform.ratelimit.rule.RequestContext;
import com.company.platform.ratelimit.rule.RulePriority;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Strategy for resolving IP-based rate limit keys.
 * Key format: serviceName:IP:ipAddress
 * Example: kyc-service:IP:192.168.1.1
 */
public class IpKeyStrategy implements RateLimitKeyStrategy {
    
    private static final Logger log = LoggerFactory.getLogger(IpKeyStrategy.class);
    private static final String KEY_SEPARATOR = ":";
    
    @Override
    public String resolveKey(RateLimitRule rule, RequestContext ctx, String serviceName) {
        String ip = ctx.getIp();
        if (ip == null || ip.isEmpty()) {
            log.warn("IP address is null or empty for IP rule, using 'unknown'");
            ip = "unknown";
        }
        
        String key = serviceName + KEY_SEPARATOR + RulePriority.IP.name() + KEY_SEPARATOR + ip;
        log.debug("Resolved IP key: {}", key);
        return key;
    }
    
    @Override
    public boolean canHandle(RateLimitRule rule) {
        return rule != null && rule.getType() == RulePriority.IP;
    }
}
