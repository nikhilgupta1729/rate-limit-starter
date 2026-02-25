package com.company.platform.ratelimit.newrelic;

import com.company.platform.ratelimit.bucket.BucketManager;
import com.company.platform.ratelimit.exception.RateLimitExceededException;
import com.company.platform.ratelimit.rule.RateLimitRule;
import com.company.platform.ratelimit.rule.RequestContext;
import com.newrelic.api.agent.NewRelic;
import com.newrelic.api.agent.Transaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;

/**
 * New Relic observability for rate limiting.
 * <p>
 * Three distinct states: PASSED, VIOLATION_MONITOR (limit exceeded but MONITOR mode, request allowed),
 * BLOCKED (ENFORCE mode, 429 returned).
 * <p>
 * Records: transaction name RateLimit/{ruleName}; ratelimit.* attributes; RateLimitEvent when BLOCKED or
 * VIOLATION_MONITOR; metrics Blocked, MonitorViolation, Passed, LatencyMs.
 */
public class NewRelicRateLimitHelper {

    private static final Logger log = LoggerFactory.getLogger(NewRelicRateLimitHelper.class);

    public static final String EVENT_NAME = "RateLimitEvent";
    public static final String METRIC_BLOCKED = "Custom/RateLimit/Blocked";
    public static final String METRIC_PASSED = "Custom/RateLimit/Passed";
    public static final String METRIC_MONITOR_VIOLATION = "Custom/RateLimit/MonitorViolation";
    public static final String METRIC_LATENCY_MS = "Custom/RateLimit/LatencyMs";

    public static final String ATTR_CLIENT_ID = "ratelimit.clientId";
    public static final String ATTR_USER_ID = "ratelimit.userId";
    public static final String ATTR_IP = "ratelimit.ip";
    public static final String ATTR_API = "ratelimit.api";
    public static final String ATTR_RULE_NAME = "ratelimit.ruleName";
    public static final String ATTR_RULE_TYPE = "ratelimit.ruleType";
    public static final String ATTR_LIMIT_CONFIGURED = "ratelimit.limitConfigured";
    public static final String ATTR_REMAINING_QUOTA = "ratelimit.remainingQuota";
    public static final String ATTR_WINDOW_SECONDS = "ratelimit.windowSeconds";
    public static final String ATTR_STATUS = "ratelimit.status";
    public static final String ATTR_MODE = "ratelimit.mode";
    public static final String ATTR_LATENCY_MS = "ratelimit.latencyMs";
    public static final String ATTR_DEBUG = "ratelimit.debug";

    public static final String STATUS_PASSED = "PASSED";
    public static final String STATUS_VIOLATION_MONITOR = "VIOLATION_MONITOR";
    public static final String STATUS_BLOCKED = "BLOCKED";

    /**
     * Records rate limit outcome (status-based). Preferred when MONITOR vs ENFORCE matters.
     */
    public void recordRateLimitEvent(
            String status,
            String mode,
            String apiName,
            RequestContext ctx,
            RateLimitRule rule,
            BucketManager.ConsumptionResult result,
            long elapsedMs) {
        try {
            String ruleType = rule != null ? rule.getType().name() : "UNKNOWN";
            String ruleName = buildRuleName(rule);
            long limitConfigured = rule != null ? rule.getCapacity() : 0;
            long rawRemaining = result != null ? result.getRemainingTokens() : 0;
            // Cap at capacity: remaining cannot exceed limit (avoids impossible values from backend)
            long remainingQuota = (limitConfigured > 0 && rawRemaining > limitConfigured)
                    ? limitConfigured
                    : rawRemaining;
            if (rawRemaining > limitConfigured && limitConfigured > 0) {
                log.debug("Capped ratelimit.remainingQuota {} at limitConfigured {} for ruleName={}",
                        rawRemaining, limitConfigured, buildRuleName(rule));
            }
            long windowSeconds = (rule != null && rule.getRefillDuration() != null)
                    ? rule.getRefillDuration().getSeconds() : 0;
            String apiSafe = sanitizeApiForAttribute(apiName);

            NewRelic.setTransactionName(null, "RateLimit/" + sanitizeRuleName(ruleName));
            attachTransactionAttributes(ctx, apiSafe, ruleName, ruleType, limitConfigured, remainingQuota,
                    windowSeconds, status, nullToEmpty(mode), elapsedMs);

            if (elapsedMs >= 0) {
                NewRelic.recordMetric(METRIC_LATENCY_MS, (float) elapsedMs);
            }

            boolean recordEvent = STATUS_BLOCKED.equals(status) || STATUS_VIOLATION_MONITOR.equals(status);
            if (recordEvent) {
                Map<String, Object> eventAttrs = new HashMap<>();
                eventAttrs.put(ATTR_CLIENT_ID, nullToEmpty(ctx != null ? ctx.getClientId() : null));
                eventAttrs.put(ATTR_USER_ID, nullToEmpty(ctx != null ? ctx.getUserId() : null));
                eventAttrs.put(ATTR_IP, nullToEmpty(ctx != null ? ctx.getIp() : null));
                eventAttrs.put(ATTR_API, apiSafe);
                eventAttrs.put(ATTR_RULE_NAME, ruleName);
                eventAttrs.put(ATTR_RULE_TYPE, ruleType);
                eventAttrs.put(ATTR_LIMIT_CONFIGURED, limitConfigured);
                eventAttrs.put(ATTR_REMAINING_QUOTA, remainingQuota);
                eventAttrs.put(ATTR_WINDOW_SECONDS, windowSeconds);
                eventAttrs.put(ATTR_STATUS, status);
                eventAttrs.put(ATTR_MODE, nullToEmpty(mode));
                if (elapsedMs >= 0) {
                    eventAttrs.put(ATTR_LATENCY_MS, elapsedMs);
                }
                NewRelic.getAgent().getInsights().recordCustomEvent(EVENT_NAME, eventAttrs);
            }

            if (STATUS_BLOCKED.equals(status)) {
                NewRelic.incrementCounter(METRIC_BLOCKED);
                NewRelic.noticeError(new RateLimitExceededException(
                        "Rate limit exceeded (429)", ruleType,
                        result != null ? result.getRetryAfterSeconds() : 0,
                        remainingQuota));
            } else if (STATUS_VIOLATION_MONITOR.equals(status)) {
                NewRelic.incrementCounter(METRIC_MONITOR_VIOLATION);
            } else {
                NewRelic.incrementCounter(METRIC_PASSED);
            }
        } catch (Throwable t) {
            log.debug("New Relic rate limit instrumentation failed (agent may be absent)", t);
        }
    }

    /**
     * Backward-compatible: maps blocked to status (BLOCKED or PASSED) and mode ENFORCE.
     */
    public void recordRateLimitEvent(
            boolean blocked,
            String apiName,
            RequestContext ctx,
            RateLimitRule rule,
            BucketManager.ConsumptionResult result) {
        recordRateLimitEvent(blocked ? STATUS_BLOCKED : STATUS_PASSED, "ENFORCE", apiName, ctx, rule, result, -1L);
    }

    /**
     * Backward-compatible: maps blocked to status and mode ENFORCE.
     */
    public void recordRateLimitEvent(
            boolean blocked,
            String apiName,
            RequestContext ctx,
            RateLimitRule rule,
            BucketManager.ConsumptionResult result,
            long elapsedMs) {
        recordRateLimitEvent(blocked ? STATUS_BLOCKED : STATUS_PASSED, "ENFORCE", apiName, ctx, rule, result, elapsedMs);
    }

    private void attachTransactionAttributes(
            RequestContext ctx,
            String apiName,
            String ruleName,
            String ruleType,
            long limitConfigured,
            long remainingQuota,
            long windowSeconds,
            String status,
            String mode,
            long elapsedMs) {
        try {
            if (NewRelic.getAgent().getTransaction() == null) return;
            NewRelic.addCustomParameter(ATTR_DEBUG, "attached");
            NewRelic.addCustomParameter(ATTR_CLIENT_ID, nullToEmpty(ctx != null ? ctx.getClientId() : null));
            NewRelic.addCustomParameter(ATTR_USER_ID, nullToEmpty(ctx != null ? ctx.getUserId() : null));
            NewRelic.addCustomParameter(ATTR_IP, nullToEmpty(ctx != null ? ctx.getIp() : null));
            NewRelic.addCustomParameter(ATTR_API, nullToEmpty(apiName));
            NewRelic.addCustomParameter(ATTR_RULE_NAME, ruleName);
            NewRelic.addCustomParameter(ATTR_RULE_TYPE, ruleType);
            NewRelic.addCustomParameter(ATTR_LIMIT_CONFIGURED, limitConfigured);
            NewRelic.addCustomParameter(ATTR_REMAINING_QUOTA, remainingQuota);
            NewRelic.addCustomParameter(ATTR_WINDOW_SECONDS, windowSeconds);
            NewRelic.addCustomParameter(ATTR_STATUS, status);
            NewRelic.addCustomParameter(ATTR_MODE, nullToEmpty(mode));
            if (elapsedMs >= 0) {
                NewRelic.addCustomParameter(ATTR_LATENCY_MS, elapsedMs);
            }
        } catch (Throwable t) {
            log.trace("New Relic transaction attribute attachment failed", t);
        }
    }

    private static String buildRuleName(RateLimitRule rule) {
        if (rule == null) return "unknown";
        return rule.getType().name() + ":" + nullToEmpty(rule.getIdentifier());
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    /** Sanitize rule name for transaction name (bounded cardinality). */
    private static String sanitizeRuleName(String ruleName) {
        if (ruleName == null || ruleName.isEmpty()) return "unknown";
        String safe = ruleName.replaceAll("[^a-zA-Z0-9:_-]", "_");
        return safe.length() > 120 ? safe.substring(0, 120) : safe;
    }

    /** Sanitize API for attributes: no query string, bounded length (cardinality safety). */
    private static String sanitizeApiForAttribute(String apiName) {
        if (apiName == null || apiName.isEmpty()) return "";
        String withoutQuery = apiName.contains("?") ? apiName.substring(0, apiName.indexOf("?")) : apiName;
        return withoutQuery.length() > 200 ? withoutQuery.substring(0, 200) : withoutQuery;
    }
}
