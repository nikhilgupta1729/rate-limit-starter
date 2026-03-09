package com.company.platform.ratelimit.bucket;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.Refill;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;

/**
 * Local in-memory token bucket for fast rate limiting.
 */
public class LocalBucket {

    private static final Logger log = LoggerFactory.getLogger(LocalBucket.class);

    private final String key;
    private final long syncIntervalMs;
    private volatile long lastSyncTimeMs;
    private volatile Bucket bucket;

    public LocalBucket(String key, long initialCapacity, Duration refillDuration, long syncIntervalMs) {
        this.key = key;
        this.syncIntervalMs = syncIntervalMs;
        this.lastSyncTimeMs = System.currentTimeMillis();
        Bandwidth bandwidth = Bandwidth.classic(initialCapacity, Refill.greedy(initialCapacity, refillDuration));
        BucketConfiguration config = BucketConfiguration.builder().addLimit(bandwidth).build();
        this.bucket = Bucket.builder().addLimit(bandwidth).build();
        log.debug("Created local bucket: key={}, capacity={}, refillDuration={}", key, initialCapacity, refillDuration);
    }

    public boolean needsSync() {
        return (System.currentTimeMillis() - lastSyncTimeMs) >= syncIntervalMs;
    }

    public ConsumptionProbe tryConsume() {
        return bucket.tryConsumeAndReturnRemaining(1);
    }

    public void syncWithDistributed(long tokensToAdd) {
        lastSyncTimeMs = System.currentTimeMillis();
        long capacity = Math.max(1, tokensToAdd);
        Bandwidth bandwidth = Bandwidth.classic(capacity, Refill.greedy(capacity, Duration.ofMinutes(1)));
        this.bucket = Bucket.builder().addLimit(bandwidth).build();
        log.debug("Synced local bucket with {} fresh tokens: key={}", tokensToAdd, key);
    }

    public String getKey() {
        return key;
    }
}
