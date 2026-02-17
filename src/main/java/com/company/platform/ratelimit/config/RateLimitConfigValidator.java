package com.company.platform.ratelimit.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.PostConstruct;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validates rate limit configuration at application startup.
 * Fails fast with clear error messages to prevent misconfiguration in production.
 */
public class RateLimitConfigValidator {
    
    private static final Logger log = LoggerFactory.getLogger(RateLimitConfigValidator.class);
    
    private static final Pattern REFILL_RATE_PATTERN = Pattern.compile("^(\\d+)/(sec|second|min|minute|hour|day)s?$");
    
    private final RateLimitProperties properties;
    
    public RateLimitConfigValidator(RateLimitProperties properties) {
        this.properties = properties;
    }
    
    @PostConstruct
    public void validate() {
        log.info("Validating rate limit configuration...");
        
        if (!properties.isEnabled()) {
            log.info("Rate limiting is disabled, skipping validation");
            return;
        }
        
        validateDefaultRule();
        validateRulePriority();
        validateApiRules();
        validateClientRules();
        validateUserRules();
        validateIpRules();
        
        log.info("Rate limit configuration validated successfully");
    }
    
    /**
     * Validates that default rule exists and is properly configured.
     */
    private void validateDefaultRule() {
        if (properties.getDefaultRule() == null) {
            throw new IllegalStateException(
                "Rate limiting is enabled but 'rateLimiting.defaultRule' is not configured. " +
                "Either disable rate limiting (rateLimiting.enabled=false) or provide a default rule."
            );
        }
        
        DefaultRuleConfig defaultRule = properties.getDefaultRule();
        
        validateCapacity(defaultRule.getCapacity(), "rateLimiting.defaultRule");
        validateRefillRate(defaultRule.getRefillRate(), "rateLimiting.defaultRule");
    }
    
    /**
     * Validates rule priority configuration.
     */
    private void validateRulePriority() {
        List<RulePriority> rulePriority = properties.getRulePriority();
        
        if (rulePriority == null || rulePriority.isEmpty()) {
            throw new IllegalStateException(
                "Rate limiting is enabled but 'rateLimiting.rulePriority' is empty. " +
                "You must define the order of rule evaluation (e.g., API, CLIENT, USER, IP, DEFAULT)."
            );
        }
        
        // Check if DEFAULT exists and is last
        boolean hasDefault = false;
        for (int i = 0; i < rulePriority.size(); i++) {
            RulePriority priority = rulePriority.get(i);
            String type = priority.getType();
            
            if (type == null || type.trim().isEmpty()) {
                throw new IllegalStateException(
                    "Rule priority at index " + i + " has null or empty type"
                );
            }
            
            if ("DEFAULT".equalsIgnoreCase(type)) {
                hasDefault = true;
                if (i != rulePriority.size() - 1) {
                    throw new IllegalStateException(
                        "Rule priority 'DEFAULT' must be the last entry in 'rateLimiting.rulePriority'. " +
                        "Current position: " + i + ", expected: " + (rulePriority.size() - 1) + ". " +
                        "DEFAULT acts as a fallback and should be evaluated last."
                    );
                }
            }
        }
        
        if (!hasDefault) {
            throw new IllegalStateException(
                "Rule priority must include 'DEFAULT' as the last entry. " +
                "This ensures all requests have a fallback rate limit."
            );
        }
        
        // Check for duplicate types
        Set<String> seenTypes = new HashSet<>();
        for (RulePriority priority : rulePriority) {
            String normalizedType = priority.getType().toUpperCase();
            if (!seenTypes.add(normalizedType)) {
                throw new IllegalStateException(
                    "Duplicate rule type '" + priority.getType() + "' found in 'rateLimiting.rulePriority'. " +
                    "Each rule type must appear only once."
                );
            }
        }
    }
    
    /**
     * Validates API-specific rules.
     */
    private void validateApiRules() {
        Map<String, ApiRuleConfig> apis = properties.getApis();
        if (apis == null || apis.isEmpty()) {
            return;
        }
        
        checkForDuplicateKeys(apis.keySet(), "APIs");
        
        for (Map.Entry<String, ApiRuleConfig> entry : apis.entrySet()) {
            String apiKey = entry.getKey();
            ApiRuleConfig config = entry.getValue();
            
            if (config == null) {
                throw new IllegalStateException(
                    "API rule for key '" + apiKey + "' is null"
                );
            }
            
            String context = "rateLimiting.apis[" + apiKey + "]";
            validateCapacity(config.getCapacity(), context);
            validateRefillRate(config.getRefillRate(), context);
        }
    }
    
    /**
     * Validates client-specific rules.
     */
    private void validateClientRules() {
        Map<String, GroupRuleConfig> clients = properties.getClients();
        if (clients == null || clients.isEmpty()) {
            return;
        }
        
        checkForDuplicateKeys(clients.keySet(), "Clients");
        
        for (Map.Entry<String, GroupRuleConfig> entry : clients.entrySet()) {
            String clientKey = entry.getKey();
            GroupRuleConfig config = entry.getValue();
            
            if (config == null) {
                throw new IllegalStateException(
                    "Client rule for key '" + clientKey + "' is null"
                );
            }
            
            String context = "rateLimiting.clients[" + clientKey + "]";
            validateCapacity(config.getCapacity(), context);
            validateRefillRate(config.getRefillRate(), context);
        }
    }
    
    /**
     * Validates user-specific rules.
     */
    private void validateUserRules() {
        Map<String, GroupRuleConfig> users = properties.getUsers();
        if (users == null || users.isEmpty()) {
            return;
        }
        
        checkForDuplicateKeys(users.keySet(), "Users");
        
        for (Map.Entry<String, GroupRuleConfig> entry : users.entrySet()) {
            String userKey = entry.getKey();
            GroupRuleConfig config = entry.getValue();
            
            if (config == null) {
                throw new IllegalStateException(
                    "User rule for key '" + userKey + "' is null"
                );
            }
            
            String context = "rateLimiting.users[" + userKey + "]";
            validateCapacity(config.getCapacity(), context);
            validateRefillRate(config.getRefillRate(), context);
        }
    }
    
    /**
     * Validates IP-specific rules.
     */
    private void validateIpRules() {
        Map<String, IpRuleConfig> ips = properties.getIps();
        if (ips == null || ips.isEmpty()) {
            return;
        }
        
        checkForDuplicateKeys(ips.keySet(), "IPs");
        
        for (Map.Entry<String, IpRuleConfig> entry : ips.entrySet()) {
            String ipKey = entry.getKey();
            IpRuleConfig config = entry.getValue();
            
            if (config == null) {
                throw new IllegalStateException(
                    "IP rule for key '" + ipKey + "' is null"
                );
            }
            
            String context = "rateLimiting.ips[" + ipKey + "]";
            validateCapacity(config.getCapacity(), context);
            validateRefillRate(config.getRefillRate(), context);
        }
    }
    
    /**
     * Validates that capacity is greater than 0.
     */
    private void validateCapacity(long capacity, String context) {
        if (capacity <= 0) {
            throw new IllegalStateException(
                "Invalid capacity in '" + context + "': " + capacity + ". " +
                "Capacity must be greater than 0 (e.g., 100, 1000)."
            );
        }
    }
    
    /**
     * Validates that refillRate matches expected format and is parseable.
     */
    private void validateRefillRate(String refillRate, String context) {
        if (refillRate == null || refillRate.trim().isEmpty()) {
            throw new IllegalStateException(
                "Invalid refillRate in '" + context + "': refillRate is null or empty. " +
                "Expected format: '<number>/<unit>' (e.g., '10/min', '100/hour', '1000/day')."
            );
        }
        
        String normalizedRate = refillRate.trim().toLowerCase();
        
        if (!REFILL_RATE_PATTERN.matcher(normalizedRate).matches()) {
            throw new IllegalStateException(
                "Invalid refillRate in '" + context + "': '" + refillRate + "'. " +
                "Expected format: '<number>/<unit>' where unit is one of: sec, second, min, minute, hour, day. " +
                "Examples: '10/min', '100/hour', '1000/day', '5/sec'."
            );
        }
        
        // Validate that the number part is positive
        String[] parts = normalizedRate.split("/");
        try {
            long tokens = Long.parseLong(parts[0]);
            if (tokens <= 0) {
                throw new IllegalStateException(
                    "Invalid refillRate in '" + context + "': '" + refillRate + "'. " +
                    "Token count must be greater than 0."
                );
            }
        } catch (NumberFormatException e) {
            throw new IllegalStateException(
                "Invalid refillRate in '" + context + "': '" + refillRate + "'. " +
                "Cannot parse token count. Expected format: '<number>/<unit>'."
            );
        }
    }
    
    /**
     * Checks for duplicate keys in a dimension (shouldn't happen with Map, but defensive check).
     */
    private void checkForDuplicateKeys(Set<String> keys, String dimensionName) {
        Set<String> normalizedKeys = new HashSet<>();
        for (String key : keys) {
            String normalized = key.toLowerCase();
            if (!normalizedKeys.add(normalized)) {
                throw new IllegalStateException(
                    "Duplicate key detected in " + dimensionName + ": '" + key + "' " +
                    "(case-insensitive comparison). Each key must be unique within its dimension."
                );
            }
        }
    }
}
