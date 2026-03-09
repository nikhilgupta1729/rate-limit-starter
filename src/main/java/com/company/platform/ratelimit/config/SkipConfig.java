package com.company.platform.ratelimit.config;

import java.util.ArrayList;
import java.util.List;

/**
 * Configuration for paths to skip from rate limiting.
 */
public class SkipConfig {

    private List<String> paths = new ArrayList<>();

    public List<String> getPaths() {
        return paths;
    }

    public void setPaths(List<String> paths) {
        this.paths = paths != null ? paths : new ArrayList<>();
    }
}
