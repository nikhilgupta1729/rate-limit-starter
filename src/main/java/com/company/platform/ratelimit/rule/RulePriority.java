package com.company.platform.ratelimit.rule;

/**
 * Rule priority types for rate limit matching.
 */
public enum RulePriority {
    API,
    CLIENT,
    USER,
    IP,
    DEFAULT
}
