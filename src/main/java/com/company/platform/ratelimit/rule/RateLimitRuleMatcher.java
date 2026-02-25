package com.company.platform.ratelimit.rule;

import com.company.platform.ratelimit.config.ApiRuleConfig;
import com.company.platform.ratelimit.config.DefaultRuleConfig;
import com.company.platform.ratelimit.config.GroupRuleConfig;
import com.company.platform.ratelimit.config.RateLimitProperties;
import com.company.platform.ratelimit.config.IpRuleConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import javax.annotation.PostConstruct;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The BRAIN of rate limiting.
 * 
 * Responsibilities:
 * 1. Reads RateLimitProperties from YAML
 * 2. Converts messy YAML rules into clean normalized RateLimitRule objects
 * 3. Iterates through rules using configured rulePriority order
 * 4. Returns exactly ONE rule for each request
 * 
 * If this class is wrong, everything is wrong.
 */
public class RateLimitRuleMatcher {
    private static final Logger log = LoggerFactory.getLogger(RateLimitRuleMatcher.class);
    
    private static final Pattern REFILL_RATE_PATTERN = Pattern.compile("^(\\d+)/(sec|second|min|minute|hour|day)s?$");
    
    private final RateLimitProperties properties;
    
    // Normalized rules organized by priority
    private final Map<RulePriority, List<RateLimitRule>> rulesByPriority = new LinkedHashMap<>();
    
    // Ordered list of priorities to check
    private List<RulePriority> priorityOrder = new ArrayList<>();
    
    public RateLimitRuleMatcher(RateLimitProperties properties) {
        this.properties = properties;
    }
    
    /**
     * Initialize and normalize all rules at startup.
     */
    @PostConstruct
    public void initialize() {
        if (!properties.isEnabled()) {
            log.info("Rate limiting is disabled, skipping rule initialization");
            return;
        }
        
        log.info("Initializing rate limit rules...");
        
        // Build priority order from configuration
        buildPriorityOrder();
        
        // Convert YAML rules to normalized runtime rules
        normalizeRules();
        
        logRuleSummary();
    }
    
    /**
     * Finds the first matching rule for the given request context.
     * Iterates through rules in priority order and returns the first match.
     * 
     * @param ctx the request context
     * @return the matching rate limit rule (always returns a rule due to DEFAULT fallback)
     */
    public RateLimitRule findMatchingRule(RequestContext ctx) {
        if (ctx == null) {
            log.warn("RequestContext is null, returning default rule");
            return getDefaultRule();
        }
        
        // Iterate through priorities in configured order
        for (RulePriority priority : priorityOrder) {
            List<RateLimitRule> rules = rulesByPriority.get(priority);
            if (rules == null || rules.isEmpty()) {
                continue;
            }
            
            // Check each rule of this priority type
            for (RateLimitRule rule : rules) {
                if (rule.matches(ctx)) {
                    log.debug("Matched rule: {} for context: API={}, Method={}, Client={}, User={}, IP={}", 
                            rule, ctx.getApi(), ctx.getMethod(), ctx.getClientId(), ctx.getUserId(), ctx.getIp());
                    return rule;
                }
            }
        }
        
        // Should never reach here due to DEFAULT rule, but defensive fallback
        log.warn("No rule matched for context (should not happen): API={}, Method={}, Client={}, User={}, IP={}", 
                ctx.getApi(), ctx.getMethod(), ctx.getClientId(), ctx.getUserId(), ctx.getIp());
        return getDefaultRule();
    }
    
    /**
     * Builds the priority order from configuration.
     */
    private void buildPriorityOrder() {
        priorityOrder = new ArrayList<>();
        
        if (properties.getRulePriority() != null) {
            for (com.company.platform.ratelimit.config.RulePriority configPriority : properties.getRulePriority()) {
                try {
                    RulePriority priority = RulePriority.valueOf(configPriority.getType().toUpperCase());
                    priorityOrder.add(priority);
                } catch (IllegalArgumentException e) {
                    log.warn("Unknown rule priority type: {}, skipping", configPriority.getType());
                }
            }
        }
        
        log.info("Rule priority order: {}", priorityOrder);
    }
    
    /**
     * Normalizes all rules from YAML configuration into runtime objects.
     */
    private void normalizeRules() {
        // Initialize empty lists for each priority
        for (RulePriority priority : RulePriority.values()) {
            rulesByPriority.put(priority, new ArrayList<>());
        }
        
        // Normalize API rules
        if (properties.getApis() != null) {
            for (Map.Entry<String, ApiRuleConfig> entry : properties.getApis().entrySet()) {
                String apiPath = entry.getKey();
                ApiRuleConfig config = entry.getValue();
                
                // Normalize API path - Spring Boot may have already normalized it
                // Ensure consistent format for matching
                String normalizedApiPath = normalizeApiPath(apiPath);
                
                RateLimitRule rule = new RateLimitRule(
                    RulePriority.API,
                    normalizedApiPath,
                    config.getCapacity(),
                    parseRefillRate(config.getRefillRate())
                );
                
                rulesByPriority.get(RulePriority.API).add(rule);
            }
        }
        
        // Normalize CLIENT rules (specific identifiers first, "all" wildcard last so exact match wins)
        if (properties.getClients() != null) {
            List<RateLimitRule> clientRules = rulesByPriority.get(RulePriority.CLIENT);
            for (Map.Entry<String, GroupRuleConfig> entry : properties.getClients().entrySet()) {
                if (!"all".equalsIgnoreCase(entry.getKey())) {
                    GroupRuleConfig config = entry.getValue();
                    clientRules.add(new RateLimitRule(RulePriority.CLIENT, entry.getKey(), config.getCapacity(), parseRefillRate(config.getRefillRate())));
                }
            }
            for (Map.Entry<String, GroupRuleConfig> entry : properties.getClients().entrySet()) {
                if ("all".equalsIgnoreCase(entry.getKey())) {
                    GroupRuleConfig config = entry.getValue();
                    clientRules.add(new RateLimitRule(RulePriority.CLIENT, entry.getKey(), config.getCapacity(), parseRefillRate(config.getRefillRate())));
                }
            }
        }
        
        // Normalize USER rules (specific identifiers first, "all" wildcard last)
        if (properties.getUsers() != null) {
            List<RateLimitRule> userRules = rulesByPriority.get(RulePriority.USER);
            for (Map.Entry<String, GroupRuleConfig> entry : properties.getUsers().entrySet()) {
                if (!"all".equalsIgnoreCase(entry.getKey())) {
                    GroupRuleConfig config = entry.getValue();
                    userRules.add(new RateLimitRule(RulePriority.USER, entry.getKey(), config.getCapacity(), parseRefillRate(config.getRefillRate())));
                }
            }
            for (Map.Entry<String, GroupRuleConfig> entry : properties.getUsers().entrySet()) {
                if ("all".equalsIgnoreCase(entry.getKey())) {
                    GroupRuleConfig config = entry.getValue();
                    userRules.add(new RateLimitRule(RulePriority.USER, entry.getKey(), config.getCapacity(), parseRefillRate(config.getRefillRate())));
                }
            }
        }
        
        // Normalize IP rules (specific identifiers first, "all" wildcard last)
        if (properties.getIps() != null) {
            List<RateLimitRule> ipRules = rulesByPriority.get(RulePriority.IP);
            for (Map.Entry<String, IpRuleConfig> entry : properties.getIps().entrySet()) {
                if (!"all".equalsIgnoreCase(entry.getKey())) {
                    IpRuleConfig config = entry.getValue();
                    ipRules.add(new RateLimitRule(RulePriority.IP, entry.getKey(), config.getCapacity(), parseRefillRate(config.getRefillRate())));
                }
            }
            for (Map.Entry<String, IpRuleConfig> entry : properties.getIps().entrySet()) {
                if ("all".equalsIgnoreCase(entry.getKey())) {
                    IpRuleConfig config = entry.getValue();
                    ipRules.add(new RateLimitRule(RulePriority.IP, entry.getKey(), config.getCapacity(), parseRefillRate(config.getRefillRate())));
                }
            }
        }
        
        // Normalize DEFAULT rule (always present due to validation)
        DefaultRuleConfig defaultConfig = properties.getDefaultRule();
        if (defaultConfig != null) {
            RateLimitRule defaultRule = new RateLimitRule(
                RulePriority.DEFAULT,
                null,  // DEFAULT has no specific identifier
                defaultConfig.getCapacity(),
                parseRefillRate(defaultConfig.getRefillRate())
            );
            
            rulesByPriority.get(RulePriority.DEFAULT).add(defaultRule);
        }
    }
    
    /**
     * Normalizes API path for consistent matching.
     * Removes ALL slashes and converts to lowercase to match Spring Boot's property normalization.
     * 
     * Spring Boot's ConfigurationProperties removes all special characters from map keys,
     * so we normalize both the configured rule and incoming request for matching.
     * 
     * Examples:
     * "/api/orders" → "apiorders"
     * "/API/Orders/" → "apiorders"
     * "api-orders" → "api-orders"
     * 
     * @param apiPath the API path to normalize
     * @return normalized API path
     */
    private String normalizeApiPath(String apiPath) {
        if (apiPath == null || apiPath.isEmpty()) {
            return apiPath;
        }
        // Remove ALL slashes to match Spring Boot's normalization
        return apiPath.replace("/", "").toLowerCase();
    }
    
    /**
     * Parses refillRate string (e.g., "10/min") into Duration.
     * 
     * @param refillRate the rate string (e.g., "10/min", "100/hour")
     * @return Duration object representing the refill period
     */
    private Duration parseRefillRate(String refillRate) {
        if (refillRate == null || refillRate.trim().isEmpty()) {
            throw new IllegalArgumentException("RefillRate cannot be null or empty");
        }
        
        String normalized = refillRate.trim().toLowerCase();
        Matcher matcher = REFILL_RATE_PATTERN.matcher(normalized);
        
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Invalid refillRate format: " + refillRate);
        }
        
        // Extract tokens (not used for Duration, but kept for future use)
        String tokensStr = matcher.group(1);
        long tokens = Long.parseLong(tokensStr);
        
        // Extract time unit
        String unit = matcher.group(2);
        
        // Convert to Duration based on unit
        switch (unit) {
            case "sec":
            case "second":
                return Duration.ofSeconds(1);
                
            case "min":
            case "minute":
                return Duration.ofMinutes(1);
                
            case "hour":
                return Duration.ofHours(1);
                
            case "day":
                return Duration.ofDays(1);
                
            default:
                throw new IllegalArgumentException("Unknown time unit: " + unit);
        }
    }
    
    /**
     * Returns the default fallback rule.
     */
    private RateLimitRule getDefaultRule() {
        List<RateLimitRule> defaultRules = rulesByPriority.get(RulePriority.DEFAULT);
        if (defaultRules != null && !defaultRules.isEmpty()) {
            return defaultRules.get(0);
        }
        
        // Emergency fallback (should never happen due to validation)
        log.error("No DEFAULT rule found! Creating emergency fallback rule.");
        return new RateLimitRule(RulePriority.DEFAULT, null, 100, Duration.ofMinutes(1));
    }
    
    /**
     * Logs a summary of all normalized rules.
     */
    private void logRuleSummary() {
        log.info("=== Rate Limit Rules Summary ===");
        for (RulePriority priority : priorityOrder) {
            List<RateLimitRule> rules = rulesByPriority.get(priority);
            if (rules != null && !rules.isEmpty()) {
                log.info("{}: {} rule(s)", priority, rules.size());
                for (RateLimitRule rule : rules) {
                    log.debug("  - {}", rule);
                }
            }
        }
        log.info("================================");
    }
    
    /**
     * Gets all rules for a specific priority (for testing/debugging).
     */
    public List<RateLimitRule> getRulesForPriority(RulePriority priority) {
        return new ArrayList<>(rulesByPriority.getOrDefault(priority, new ArrayList<>()));
    }
    
    /**
     * Gets the configured priority order (for testing/debugging).
     */
    public List<RulePriority> getPriorityOrder() {
        return new ArrayList<>(priorityOrder);
    }
}
