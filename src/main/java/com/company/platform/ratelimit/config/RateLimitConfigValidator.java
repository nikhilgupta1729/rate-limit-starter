package com.company.platform.ratelimit.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.PostConstruct;
import java.util.List;

/**
 * Validates rate limit configuration at startup.
 */
public class RateLimitConfigValidator {

    private static final Logger log = LoggerFactory.getLogger(RateLimitConfigValidator.class);

    private final RateLimitProperties properties;

    public RateLimitConfigValidator(RateLimitProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    public void validate() {
        if (!properties.isEnabled()) {
            log.info("Rate limiting is disabled, skipping validation");
            return;
        }
        validateRulePriority();
        validateDefaultRule();
        log.info("Rate limit configuration validated successfully");
    }

    private void validateRulePriority() {
        List<RulePriority> rulePriority = properties.getRulePriority();
        if (rulePriority == null || rulePriority.isEmpty()) {
            throw new IllegalStateException(
                    "rate-limiting.rule-priority is required when enabled. " +
                    "You must define the order of rule evaluation (e.g., API, CLIENT, USER, IP, DEFAULT).");
        }
        for (int i = 0; i < rulePriority.size(); i++) {
            RulePriority priority = rulePriority.get(i);
            String type = priority.getType();
            if (type == null || type.trim().isEmpty()) {
                throw new IllegalStateException(
                        "Rule priority at index " + i + " has null or empty type");
            }
            if ("DEFAULT".equalsIgnoreCase(type) && i < rulePriority.size() - 1) {
                throw new IllegalStateException(
                        "DEFAULT rule must be last in rule-priority");
            }
        }
        for (RulePriority p : rulePriority) {
            for (RulePriority q : rulePriority) {
                if (p != q && p.getType() != null && p.getType().equalsIgnoreCase(q.getType())) {
                    throw new IllegalStateException(
                            "Duplicate rule type '" + p.getType() + "' found in rate-limiting.rule-priority.");
                }
            }
        }
    }

    private void validateDefaultRule() {
        if (properties.getDefaultRule() == null) {
            throw new IllegalStateException("rate-limiting.default-rule is required");
        }
    }
}
