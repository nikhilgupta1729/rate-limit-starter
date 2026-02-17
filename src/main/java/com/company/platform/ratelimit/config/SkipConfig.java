package com.company.platform.ratelimit.config;

import java.util.ArrayList;
import java.util.List;

/**
 * Configuration for paths to skip from rate limiting.
 * 
 * Typically used for:
 * - Health checks (/health, /actuator/health)
 * - Metrics endpoints (/metrics, /actuator/metrics)
 * - Internal monitoring endpoints
 */
public class SkipConfig {
    
    /**
     * List of path patterns to exclude from rate limiting.
     * Supports Ant-style patterns:
     * - /health (exact match)
     * - /actuator/* (single level wildcard)
     * - /internal/** (multi-level wildcard)
     */
    private List<String> paths = new ArrayList<>();
    
    public SkipConfig() {
    }
    
    public List<String> getPaths() {
        return paths;
    }
    
    public void setPaths(List<String> paths) {
        this.paths = paths;
    }
}
