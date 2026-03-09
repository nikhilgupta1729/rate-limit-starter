package com.company.platform.ratelimit.config;

/**
 * Rate limiting mode.
 */
public enum Mode {
    ENFORCE,  // Block with 429 when limit exceeded
    MONITOR   // Log and metric only, allow request
}
