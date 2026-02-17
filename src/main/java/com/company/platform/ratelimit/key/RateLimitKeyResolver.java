package com.company.platform.ratelimit.key;

import com.company.platform.ratelimit.rule.RateLimitRule;
import com.company.platform.ratelimit.rule.RequestContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import java.util.List;

/**
 * Orchestrator for resolving Redis keys for rate limiting.
 * Uses the Strategy pattern to delegate key resolution to specific strategies.
 * 
 * Key Format (NON-NEGOTIABLE):
 *   serviceName:ruleType:identifier
 * 
 * Examples:
 *   - serviceA:API:/api/orders
 *   - serviceA:CLIENT:client1
 *   - serviceA:USER:user123
 *   - serviceA:IP:192.168.1.1
 *   - serviceA:DEFAULT:all
 * 
 * This format is explicitly required by management and must not be changed.
 */
public class RateLimitKeyResolver {
    private static final Logger log = LoggerFactory.getLogger(RateLimitKeyResolver.class);
    
    @Value("${spring.application.name:default-service}")
    private String serviceName;
    
    private final List<RateLimitKeyStrategy> strategies;
    
    /**
     * Constructor with auto-wired strategies.
     * Spring will automatically inject all beans implementing RateLimitKeyStrategy.
     * 
     * @param strategies list of available key resolution strategies
     */
    @Autowired
    public RateLimitKeyResolver(List<RateLimitKeyStrategy> strategies) {
        this.strategies = strategies;
        log.info("RateLimitKeyResolver initialized with {} strategies", strategies.size());
    }
    
    /**
     * Resolves the Redis key for the given rule and request context.
     * Delegates to the appropriate strategy based on rule type.
     * 
     * @param rule the rate limit rule
     * @param ctx the request context
     * @return Redis key in format: serviceName:ruleType:identifier
     */
    public String resolveKey(RateLimitRule rule, RequestContext ctx) {
        if (rule == null) {
            log.error("RateLimitRule is null, cannot resolve key");
            throw new IllegalArgumentException("RateLimitRule cannot be null");
        }
        
        if (ctx == null) {
            log.error("RequestContext is null, cannot resolve key");
            throw new IllegalArgumentException("RequestContext cannot be null");
        }
        
        // Find the appropriate strategy
        for (RateLimitKeyStrategy strategy : strategies) {
            if (strategy.canHandle(rule)) {
                String key = strategy.resolveKey(rule, ctx, serviceName);
                log.debug("Resolved key: {} using strategy: {}", key, strategy.getClass().getSimpleName());
                return key;
            }
        }
        
        // Fallback (should never happen if DefaultKeyStrategy exists)
        log.error("No strategy found for rule type: {}, using fallback", rule.getType());
        return serviceName + ":DEFAULT:all";
    }
    
    /**
     * Allows setting the service name programmatically (useful for testing).
     * 
     * @param serviceName the service name to use
     */
    public void setServiceName(String serviceName) {
        this.serviceName = serviceName;
    }
    
    /**
     * Gets the current service name.
     * 
     * @return the service name
     */
    public String getServiceName() {
        return serviceName;
    }
}
