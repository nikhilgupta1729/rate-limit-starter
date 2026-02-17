package com.company.platform.ratelimit.bucket;

import com.company.platform.ratelimit.rule.RateLimitRule;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.Refill;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;

import java.time.Duration;

/**
 * Factory for creating Bucket4j configurations from rate limit rules.
 * Handles bucket configuration and TTL calculation.
 */
public class BucketConfigurationFactory {
    
    private static final Logger log = LoggerFactory.getLogger(BucketConfigurationFactory.class);
    
    @Value("${rate-limiting.bucket.minimum-ttl-seconds:60}")
    private long minimumTtlSeconds;
    
    /**
     * Creates a Bucket4j configuration from a rate limit rule.
     * 
     * @param rule the rate limit rule
     * @return Bucket4j configuration
     */
    public BucketConfiguration createConfiguration(RateLimitRule rule) {
        if (rule == null) {
            throw new IllegalArgumentException("RateLimitRule cannot be null");
        }
        
        long capacity = rule.getCapacity();
        Duration refillDuration = rule.getRefillDuration();
        
        // Create bandwidth with greedy refill strategy
        // Tokens are refilled at a steady rate over time
        Bandwidth bandwidth = Bandwidth.classic(
            capacity,
            Refill.greedy(capacity, refillDuration)
        );
        
        BucketConfiguration config = BucketConfiguration.builder()
            .addLimit(bandwidth)
            .build();
        
        log.debug("Created bucket configuration: capacity={}, refillDuration={}", 
                capacity, refillDuration);
        
        return config;
    }
    
    /**
     * Calculates the TTL for a bucket based on the refill duration.
     * 
     * Formula: TTL = max(refillDuration * 2, minimumTTL)
     * 
     * This ensures buckets expire after inactivity but not too quickly.
     * 
     * @param rule the rate limit rule
     * @return TTL duration
     */
    public Duration calculateTtl(RateLimitRule rule) {
        if (rule == null) {
            throw new IllegalArgumentException("RateLimitRule cannot be null");
        }
        
        Duration refillDuration = rule.getRefillDuration();
        Duration calculatedTtl = refillDuration.multipliedBy(2);
        Duration minimumTtl = Duration.ofSeconds(minimumTtlSeconds);
        
        // Use the maximum of calculated TTL and minimum TTL
        Duration ttl = calculatedTtl.compareTo(minimumTtl) > 0 ? calculatedTtl : minimumTtl;
        
        log.debug("Calculated TTL: {} (refillDuration={}, minimumTtl={})", 
                ttl, refillDuration, minimumTtl);
        
        return ttl;
    }
    
    /**
     * Sets the minimum TTL in seconds (useful for testing).
     * 
     * @param minimumTtlSeconds minimum TTL in seconds
     */
    public void setMinimumTtlSeconds(long minimumTtlSeconds) {
        this.minimumTtlSeconds = minimumTtlSeconds;
    }
    
    /**
     * Gets the minimum TTL in seconds.
     * 
     * @return minimum TTL in seconds
     */
    public long getMinimumTtlSeconds() {
        return minimumTtlSeconds;
    }
}
