package com.company.platform.ratelimit.config;

/**
 * Default fallback rate limit rule configuration.
 */
public class DefaultRuleConfig {

    private long capacity;
    private String refillRate;

    public long getCapacity() {
        return capacity;
    }

    public void setCapacity(long capacity) {
        this.capacity = capacity;
    }

    public String getRefillRate() {
        return refillRate;
    }

    public void setRefillRate(String refillRate) {
        this.refillRate = refillRate;
    }
}
