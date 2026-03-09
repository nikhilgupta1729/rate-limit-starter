package com.company.platform.ratelimit.rule;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;

/**
 * Normalized rate limit rule for runtime evaluation.
 * Represents a single rate limit rule after parsing from configuration.
 */
public class RateLimitRule {
    
    private static final Logger log = LoggerFactory.getLogger(RateLimitRule.class);
    
    private final RulePriority type;
    private final String identifier;
    private final long capacity;
    private final Duration refillDuration;
    
    public RateLimitRule(RulePriority type, String identifier, long capacity, Duration refillDuration) {
        this.type = type;
        this.identifier = identifier;
        this.capacity = capacity;
        this.refillDuration = refillDuration;
    }
    
    /**
     * Checks if this rule matches the given request context.
     * 
     * @param ctx the request context containing API path, client ID, user ID, and IP
     * @return true if this rule should be applied to the request
     */
    public boolean matches(RequestContext ctx) {
        if (ctx == null) {
            return false;
        }
        
        switch (type) {
            case API:
                return matchesIdentifier(identifier, ctx.getApi());
                
            case CLIENT:
                return matchesIdentifier(identifier, ctx.getClientId());
                
            case USER:
                return matchesIdentifier(identifier, ctx.getUserId());
                
            case IP:
                return matchesIdentifier(identifier, ctx.getIp());
                
            case DEFAULT:
                // DEFAULT always matches (fallback rule)
                return true;
                
            default:
                return false;
        }
    }
    
    /**
     * Checks if the identifier matches the value from context.
     * Supports wildcard "all" which matches any value.
     * 
     * CRITICAL FIX: Check EXACT match before wildcard "all" to prevent "all" from shadowing specific rules.
     * 
     * @param identifier the rule identifier (can be "all" for wildcard)
     * @param contextValue the value from request context
     * @return true if matches
     */
    private boolean matchesIdentifier(String identifier, String contextValue) {
        if (identifier == null) {
            log.debug("matchesIdentifier: identifier is null, returning false");
            return false;
        }
        
        if (contextValue == null) {
            log.debug("matchesIdentifier: contextValue is null for identifier='{}', returning false", identifier);
            return false;
        }
        
        // For API rules: use normalized comparison (trim, trailing slash) - preserves slashes for bracket notation
        if (type == RulePriority.API) {
            // Check exact match first (before "all")
            if (!("all".equalsIgnoreCase(identifier))) {
                String normalizedIdentifier = normalizeApiForMatching(identifier);
                String normalizedContext = normalizeApiForMatching(contextValue);
                boolean matches = normalizedIdentifier.equals(normalizedContext);
                log.debug("API EXACT: identifier='{}' vs context='{}' → {}", 
                        normalizedIdentifier, normalizedContext, matches);
                if (matches) {
                    return true;
                }
            }
            
            // Check "all" wildcard last
            if ("all".equalsIgnoreCase(identifier)) {
                log.debug("API WILDCARD: 'all' matches context='{}'", contextValue);
                return true;
            }
            
            return false;
        }
        
        // For CLIENT, USER, IP: trim and case-insensitive match so headers like "Basic-Client" or " basic-client " match
        String normalizedContext = contextValue != null ? contextValue.trim() : "";
        boolean exactMatch = identifier.equalsIgnoreCase(normalizedContext);
        if (exactMatch) {
            log.debug("EXACT MATCH: '{}' == '{}' (type={})", identifier, normalizedContext, type);
            return true;
        }
        
        // Check wildcard "all" ONLY if no exact match
        if ("all".equalsIgnoreCase(identifier)) {
            log.debug("WILDCARD: 'all' matches '{}' (type={})", normalizedContext, type);
            return true;
        }
        
        log.debug("NO MATCH: identifier='{}' does not match contextValue='{}'", identifier, normalizedContext);
        return false;
    }
    
    /**
     * Normalizes API for matching. Preserves slashes for bracket notation keys.
     * Trim, remove trailing slash, strip query params for consistent comparison.
     */
    private String normalizeApiForMatching(String api) {
        if (api == null || api.isEmpty()) return "";
        api = api.trim();
        int q = api.indexOf('?');
        if (q >= 0) api = api.substring(0, q).trim();
        if (api.endsWith("/") && api.length() > 1) api = api.substring(0, api.length() - 1);
        return api;
    }
    
    public RulePriority getType() {
        return type;
    }
    
    public String getIdentifier() {
        return identifier;
    }
    
    public long getCapacity() {
        return capacity;
    }
    
    public Duration getRefillDuration() {
        return refillDuration;
    }
    
    @Override
    public String toString() {
        return "RateLimitRule{" +
                "type=" + type +
                ", identifier='" + identifier + '\'' +
                ", capacity=" + capacity +
                ", refillDuration=" + refillDuration +
                '}';
    }
}
