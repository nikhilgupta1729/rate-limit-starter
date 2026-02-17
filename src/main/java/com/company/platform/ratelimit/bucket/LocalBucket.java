package com.company.platform.ratelimit.bucket;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.Refill;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;

/**
 * Local in-memory token bucket for fast, local rate limiting.
 * 
 * This bucket handles 80-95% of requests at memory speed, avoiding Redis calls.
 * When exhausted, it triggers a synchronization with the distributed bucket.
 * 
 * Key features:
 * - Starts with a fraction of global capacity (e.g., 20%)
 * - Syncs with distributed bucket periodically
 * - Can be refilled with fresh tokens from distributed bucket
 */
public class LocalBucket {
    
    private static final Logger log = LoggerFactory.getLogger(LocalBucket.class);
    
    private final String key;
    private Bucket bucket;
    private final long syncIntervalMillis;
    private final Duration refillDuration;
    private volatile Instant lastSyncTime;
    private volatile long currentCapacity;
    
    /**
     * Creates a new local bucket with specified capacity.
     * 
     * @param key the bucket key
     * @param initialCapacity initial token capacity (fraction of global)
     * @param refillDuration refill duration for the bucket
     * @param syncIntervalMillis sync interval in milliseconds
     */
    public LocalBucket(String key, long initialCapacity, Duration refillDuration, long syncIntervalMillis) {
        this.key = key;
        this.currentCapacity = initialCapacity;
        this.refillDuration = refillDuration;
        this.syncIntervalMillis = syncIntervalMillis;
        this.lastSyncTime = Instant.now();
        
        // Create bucket with initial capacity
        this.bucket = createBucket(initialCapacity);
        
        log.debug("Created local bucket: key={}, capacity={}, refillDuration={}", 
                key, initialCapacity, refillDuration);
    }
    
    /**
     * Creates a Bucket4j bucket with the specified capacity.
     */
    private Bucket createBucket(long capacity) {
        Bandwidth bandwidth = Bandwidth.classic(
            capacity,
            Refill.greedy(capacity, refillDuration)
        );
        return Bucket.builder().addLimit(bandwidth).build();
    }
    
    /**
     * Attempts to consume a token from the local bucket.
     * 
     * @return consumption probe with result
     */
    public ConsumptionProbe tryConsume() {
        return bucket.tryConsumeAndReturnRemaining(1);
    }
    
    /**
     * Syncs with distributed bucket by refilling local bucket with fresh tokens.
     * This is called when the distributed bucket allows a request after local exhaustion.
     * 
     * @param tokensToAdd number of tokens to add
     */
    public void syncWithDistributed(long tokensToAdd) {
        // Create a fresh bucket with the new token amount
        this.currentCapacity = tokensToAdd;
        this.bucket = createBucket(tokensToAdd);
        this.lastSyncTime = Instant.now();
        log.debug("Synced local bucket with {} fresh tokens: key={}", tokensToAdd, key);
    }
    
    /**
     * Checks if this bucket needs synchronization with the distributed backend.
     * Synchronization is needed if the sync interval has elapsed.
     * 
     * @return true if sync is needed
     */
    public boolean needsSync() {
        long millisSinceLastSync = Instant.now().toEpochMilli() - lastSyncTime.toEpochMilli();
        return millisSinceLastSync >= syncIntervalMillis;
    }
    
    /**
     * Gets the bucket key.
     * 
     * @return the key
     */
    public String getKey() {
        return key;
    }
    
    /**
     * Gets the last sync time.
     * 
     * @return last sync time
     */
    public Instant getLastSyncTime() {
        return lastSyncTime;
    }
    
    /**
     * Gets the current capacity.
     * 
     * @return current capacity
     */
    public long getCurrentCapacity() {
        return currentCapacity;
    }
}
