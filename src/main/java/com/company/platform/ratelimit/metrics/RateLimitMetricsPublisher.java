package com.company.platform.ratelimit.metrics;

import com.company.platform.ratelimit.rule.RulePriority;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.List;

/**
 * Publishes rate limiting metrics to New Relic via Micrometer.
 * 
 * Metrics published:
 * - rate_limit.allowed - Requests allowed
 * - rate_limit.blocked - Requests blocked
 * - rate_limit.redis.error - Redis errors
 * 
 * Tags:
 * - rule_type: API, CLIENT, USER, IP, DEFAULT
 * - decision: allowed, blocked
 * 
 * New Relic automatically picks up these metrics via Micrometer integration.
 */
public class RateLimitMetricsPublisher {
    
    private static final Logger log = LoggerFactory.getLogger(RateLimitMetricsPublisher.class);
    
    // Metric names
    private static final String METRIC_ALLOWED = "rate_limit.allowed";
    private static final String METRIC_BLOCKED = "rate_limit.blocked";
    private static final String METRIC_REDIS_ERROR = "rate_limit.redis.error";
    
    // Tag keys
    private static final String TAG_RULE_TYPE = "rule_type";
    private static final String TAG_DECISION = "decision";
    
    // Decision values
    private static final String DECISION_ALLOWED = "allowed";
    private static final String DECISION_BLOCKED = "blocked";
    
    private final MeterRegistry meterRegistry;
    
    /** When meterRegistry is null, all record* methods are no-ops so the filter can register without actuator. */
    public RateLimitMetricsPublisher(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        if (meterRegistry != null) {
            log.info("RateLimitMetricsPublisher initialized with registry: {}", meterRegistry.getClass().getSimpleName());
        } else {
            log.debug("RateLimitMetricsPublisher initialized without MeterRegistry (metrics disabled)");
        }
    }
    
    /**
     * Records an allowed request.
     * 
     * @param ruleType the type of rule that allowed the request
     */
    public void recordAllowed(RulePriority ruleType) {
        if (meterRegistry == null) return;
        if (ruleType == null) ruleType = RulePriority.DEFAULT;
        List<Tag> tags = Arrays.asList(
            Tag.of(TAG_RULE_TYPE, ruleType.name()),
            Tag.of(TAG_DECISION, DECISION_ALLOWED)
        );
        
        Counter counter = Counter.builder(METRIC_ALLOWED)
                .description("Number of requests allowed by rate limiter")
                .tags(tags)
                .register(meterRegistry);
        
        counter.increment();
        
        log.debug("Recorded allowed metric: rule_type={}", ruleType);
    }
    
    /**
     * Records a blocked request.
     * 
     * @param ruleType the type of rule that blocked the request
     */
    public void recordBlocked(RulePriority ruleType) {
        if (meterRegistry == null) return;
        if (ruleType == null) ruleType = RulePriority.DEFAULT;
        List<Tag> tags = Arrays.asList(
            Tag.of(TAG_RULE_TYPE, ruleType.name()),
            Tag.of(TAG_DECISION, DECISION_BLOCKED)
        );
        
        Counter counter = Counter.builder(METRIC_BLOCKED)
                .description("Number of requests blocked by rate limiter")
                .tags(tags)
                .register(meterRegistry);
        
        counter.increment();
        
        log.debug("Recorded blocked metric: rule_type={}", ruleType);
    }
    
    /**
     * Records a Redis error.
     * 
     * @param ruleType the type of rule being processed when error occurred
     * @param errorType the type of error (e.g., "connection", "timeout", "unknown")
     */
    public void recordRedisError(RulePriority ruleType, String errorType) {
        if (meterRegistry == null) return;
        if (ruleType == null) ruleType = RulePriority.DEFAULT;
        if (errorType == null || errorType.isEmpty()) errorType = "unknown";
        List<Tag> tags = Arrays.asList(
            Tag.of(TAG_RULE_TYPE, ruleType.name()),
            Tag.of("error_type", errorType)
        );
        
        Counter counter = Counter.builder(METRIC_REDIS_ERROR)
                .description("Number of Redis errors in rate limiter")
                .tags(tags)
                .register(meterRegistry);
        
        counter.increment();
        
        log.debug("Recorded Redis error metric: rule_type={}, error_type={}", ruleType, errorType);
    }
    
    /**
     * Records a monitor mode violation (for tracking violations without blocking).
     * 
     * @param ruleType the type of rule that was violated
     */
    public void recordMonitorViolation(RulePriority ruleType) {
        if (meterRegistry == null) return;
        if (ruleType == null) ruleType = RulePriority.DEFAULT;
        List<Tag> tags = Arrays.asList(
            Tag.of(TAG_RULE_TYPE, ruleType.name()),
            Tag.of(TAG_DECISION, "monitor_violation")
        );
        
        Counter counter = Counter.builder("rate_limit.monitor.violation")
                .description("Number of rate limit violations in monitor mode")
                .tags(tags)
                .register(meterRegistry);
        
        counter.increment();
        
        log.debug("Recorded monitor violation metric: rule_type={}", ruleType);
    }
}
