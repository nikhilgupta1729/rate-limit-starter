package com.company.platform.ratelimit.config;

/**
 * Group-based rate limit rule configuration (for clients, users, IPs).
 */
public class GroupRuleConfig {
    
    private long capacity;
    private String refillRate;
    
    public GroupRuleConfig() {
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
