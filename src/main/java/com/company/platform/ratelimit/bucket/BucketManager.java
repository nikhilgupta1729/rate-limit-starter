package com.company.platform.ratelimit.bucket;

import com.company.platform.ratelimit.config.Mode;
import com.company.platform.ratelimit.config.RateLimitProperties;
import com.company.platform.ratelimit.rule.RateLimitRule;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Supplier;

/**
 * Manages rate limit buckets using Bucket4j ProxyManager with Redis backend.
 * 
 * Responsibilities:
 * - Create/fetch buckets by key
 * - Consume tokens (tryConsume)
 * - Return remaining tokens
 * - Support fail-open/fail-closed modes
 */
@ConditionalOnProperty(prefix = "rate-limiting", name = "enabled", havingValue = "true", matchIfMissing = true)
public class BucketManager {
    
    private static final Logger log = LoggerFactory.getLogger(BucketManager.class);
    
    private final ProxyManager<byte[]> proxyManager;
    private final BucketConfigurationFactory configFactory;
    private final RateLimitProperties properties;
    
    @Value("${rate-limiting.fail-open:true}")
    private boolean failOpen;
    
    public BucketManager(
            ProxyManager<byte[]> proxyManager,
            BucketConfigurationFactory configFactory,
            RateLimitProperties properties) {
        this.proxyManager = proxyManager;
        this.configFactory = configFactory;
        this.properties = properties;
    }
    
    /**
     * Attempts to consume tokens from the bucket for the given key and rule.
     * 
     * @param key the Redis key for the bucket
     * @param rule the rate limit rule
     * @return consumption result with remaining tokens and allow/deny status
     */
    public ConsumptionResult tryConsume(String key, RateLimitRule rule) {
        if (key == null || key.isEmpty()) {
            log.error("Bucket key is null or empty");
            return handleError("Invalid bucket key");
        }
        
        if (rule == null) {
            log.error("RateLimitRule is null");
            return handleError("Invalid rate limit rule");
        }
        
        try {
            // Create bucket configuration
            BucketConfiguration config = configFactory.createConfiguration(rule);
            Duration ttl = configFactory.calculateTtl(rule);
            
            // Convert String key to byte[] for Bucket4j Redis backend
            byte[] keyBytes = key.getBytes(StandardCharsets.UTF_8);
            
            // Get or create bucket using ProxyManager
            ConsumptionProbe probe = proxyManager.builder()
                .build(keyBytes, () -> config)
                .tryConsumeAndReturnRemaining(1);
            
            boolean allowed = probe.isConsumed();
            long remainingTokens = probe.getRemainingTokens();
            long nanosToWaitForRefill = probe.getNanosToWaitForRefill();
            
            if (allowed) {
                log.debug("Token consumed successfully. Key={}, Remaining={}", key, remainingTokens);
            } else {
                log.debug("Rate limit exceeded. Key={}, RetryAfter={}ms", 
                        key, nanosToWaitForRefill / 1_000_000);
            }
            
            return new ConsumptionResult(
                allowed,
                remainingTokens,
                nanosToWaitForRefill
            );
            
        } catch (Exception e) {
            log.error("Error consuming token from bucket. Key={}, Error={}", key, e.getMessage(), e);
            return handleError("Bucket operation failed: " + e.getMessage());
        }
    }
    
    /**
     * Handles errors based on fail-open or fail-closed configuration.
     * 
     * - Fail-open: Allow request on error (high availability)
     * - Fail-closed: Deny request on error (high security)
     * 
     * @param errorMessage the error message
     * @return consumption result based on failure mode
     */
    private ConsumptionResult handleError(String errorMessage) {
        if (failOpen) {
            log.warn("Fail-open mode: Allowing request despite error. Error={}", errorMessage);
            return new ConsumptionResult(true, 0, 0);
        } else {
            log.warn("Fail-closed mode: Denying request due to error. Error={}", errorMessage);
            return new ConsumptionResult(false, 0, 0);
        }
    }
    
    /**
     * Checks if rate limiting is in MONITOR mode.
     * In MONITOR mode, requests are never blocked but violations are logged.
     * 
     * @return true if in monitor mode
     */
    public boolean isMonitorMode() {
        return properties.getMode() == Mode.MONITOR;
    }
    
    /**
     * Sets the fail-open flag (useful for testing).
     * 
     * @param failOpen true for fail-open, false for fail-closed
     */
    public void setFailOpen(boolean failOpen) {
        this.failOpen = failOpen;
    }
    
    /**
     * Gets the fail-open flag.
     * 
     * @return true if fail-open is enabled
     */
    public boolean isFailOpen() {
        return failOpen;
    }
    
    /**
     * Result of a token consumption attempt.
     */
    public static class ConsumptionResult {
        private final boolean allowed;
        private final long remainingTokens;
        private final long nanosToWaitForRefill;
        
        public ConsumptionResult(boolean allowed, long remainingTokens, long nanosToWaitForRefill) {
            this.allowed = allowed;
            this.remainingTokens = remainingTokens;
            this.nanosToWaitForRefill = nanosToWaitForRefill;
        }
        
        public boolean isAllowed() {
            return allowed;
        }
        
        public long getRemainingTokens() {
            return remainingTokens;
        }
        
        public long getNanosToWaitForRefill() {
            return nanosToWaitForRefill;
        }
        
        public long getRetryAfterSeconds() {
            return nanosToWaitForRefill / 1_000_000_000;
        }
        
        @Override
        public String toString() {
            return "ConsumptionResult{" +
                    "allowed=" + allowed +
                    ", remainingTokens=" + remainingTokens +
                    ", nanosToWaitForRefill=" + nanosToWaitForRefill +
                    '}';
        }
    }
}
