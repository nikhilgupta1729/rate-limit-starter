package com.company.platform.ratelimit.config;

/**
 * API-specific rate limit rule configuration.
 */
public class ApiRuleConfig {
    
    private long capacity;
    private String refillRate;
    
    public ApiRuleConfig() {
    }
    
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
