package com.company.platform.ratelimit.config;

/**
 * IP-specific rate limit rule configuration.
 */
public class IpRuleConfig {

    private String address;
    private long capacity;
    private String refillRate;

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
