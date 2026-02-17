package com.company.platform.ratelimit.config;

/**
 * IP-specific rate limit rule configuration.
 * Supports explicit IP address specification.
 */
public class IpRuleConfig {
    
    /**
     * IP address or CIDR range.
     * Optional - if not provided, the key name will be used as the IP.
     */
    private String address;
    
    private long capacity;
    private String refillRate;
    
    public IpRuleConfig() {
    }
    
    public String getAddress() {
        return address;
    }
    
    public void setAddress(String address) {
        this.address = address;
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
