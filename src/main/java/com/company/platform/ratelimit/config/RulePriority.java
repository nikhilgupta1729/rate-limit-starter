package com.company.platform.ratelimit.config;

/**
 * Rule priority configuration to determine the order of rate limit checks.
 */
public class RulePriority {
    
    private String type;
    private int order;
    
    public RulePriority() {
    }
    
    public String getType() {
        return type;
    }
    
    public void setType(String type) {
        this.type = type;
    }
    
    public int getOrder() {
        return order;
    }
    
    public void setOrder(int order) {
        this.order = order;
    }
}
