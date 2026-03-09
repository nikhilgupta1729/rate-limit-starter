package com.company.platform.ratelimit.key;

import com.company.platform.ratelimit.rule.RateLimitRule;
import com.company.platform.ratelimit.rule.RequestContext;

/**
 * Strategy for resolving Redis keys by rule type.
 */
public interface RateLimitKeyStrategy {

    boolean canHandle(RateLimitRule rule);

    String resolveKey(RateLimitRule rule, RequestContext ctx, String serviceName);
}
