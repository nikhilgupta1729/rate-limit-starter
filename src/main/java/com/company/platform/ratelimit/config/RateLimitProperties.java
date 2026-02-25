package com.company.platform.ratelimit.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Configuration properties for rate limiting.
 */
@ConfigurationProperties(prefix = "rate-limiting")
public class RateLimitProperties {
    
    /**
     * Enable or disable rate limiting.
     */
    private boolean enabled = true;
    
    /**
     * Rate limiting mode: ENFORCE or MONITOR.
     */
    private Mode mode = Mode.ENFORCE;
    
    /**
     * Default rate limit configuration.
     * Maps to both "default" and "defaultRule" in YAML (for backward compatibility).
     */
    private DefaultRuleConfig defaultRule;
    
    /**
     * API-specific rate limit rules.
     * Key: API endpoint pattern (e.g., "/api/orders")
     * Value: Rate limit configuration for that API
     */
    private Map<String, ApiRuleConfig> apis = new LinkedHashMap<>();
    
    /**
     * Client-specific rate limit rules.
     * Key: Client identifier (e.g. premium-client, basic-client).
     * LinkedHashMap preserves YAML order so specific clients are checked before "all".
     */
    private Map<String, GroupRuleConfig> clients = new LinkedHashMap<>();
    
    /**
     * User-specific rate limit rules.
     * Key: User identifier
     * Value: Rate limit configuration for that user
     */
    private Map<String, GroupRuleConfig> users = new HashMap<>();
    
    /**
     * IP-specific rate limit rules.
     * Key: IP identifier (can be arbitrary name)
     * Value: Rate limit configuration for that IP (includes optional address field)
     */
    private Map<String, IpRuleConfig> ips = new HashMap<>();
    
    /**
     * Rule priority order to determine which rate limit rule to apply first.
     */
    private List<RulePriority> rulePriority;
    
    /**
     * Optional Redis configuration for distributed rate limiting.
     */
    private Optional<RedisConfig> redis = Optional.empty();
    
    /**
     * Configuration for paths to skip from rate limiting.
     */
    private SkipConfig skip = new SkipConfig();

    /**
     * Filter order for RateLimitFilter. Lower value = runs earlier.
     * Default 0 so the filter runs after Spring Security (order -100), allowing JWT client_id
     * to be available for client-level rate limiting (e.g. clients."all"). Set to a low value
     * (e.g. Integer.MIN_VALUE) to run before security if you do not use JWT for client identity.
     */
    private int filterOrder = 0;

    public RateLimitProperties() {
    }
    
    public boolean isEnabled() {
        return enabled;
    }
    
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
    
    public Mode getMode() {
        return mode;
    }
    
    public void setMode(Mode mode) {
        this.mode = mode;
    }
    
    public DefaultRuleConfig getDefault() {
        return defaultRule;
    }
    
    public void setDefault(DefaultRuleConfig defaultRule) {
        this.defaultRule = defaultRule;
    }
    
    public DefaultRuleConfig getDefaultRule() {
        return defaultRule;
    }
    
    public void setDefaultRule(DefaultRuleConfig defaultRule) {
        this.defaultRule = defaultRule;
    }
    
    public Map<String, ApiRuleConfig> getApis() {
        return apis;
    }
    
    public void setApis(Map<String, ApiRuleConfig> apis) {
        this.apis = apis;
    }
    
    public Map<String, GroupRuleConfig> getClients() {
        return clients;
    }
    
    public void setClients(Map<String, GroupRuleConfig> clients) {
        this.clients = clients;
    }
    
    public Map<String, GroupRuleConfig> getUsers() {
        return users;
    }
    
    public void setUsers(Map<String, GroupRuleConfig> users) {
        this.users = users;
    }
    
    public Map<String, IpRuleConfig> getIps() {
        return ips;
    }
    
    public void setIps(Map<String, IpRuleConfig> ips) {
        this.ips = ips;
    }
    
    public List<RulePriority> getRulePriority() {
        return rulePriority;
    }
    
    public void setRulePriority(List<RulePriority> rulePriority) {
        this.rulePriority = rulePriority;
    }
    
    public Optional<RedisConfig> getRedis() {
        return redis;
    }
    
    public void setRedis(Optional<RedisConfig> redis) {
        this.redis = redis;
    }
    
    public SkipConfig getSkip() {
        return skip;
    }
    
    public void setSkip(SkipConfig skip) {
        this.skip = skip;
    }

    public int getFilterOrder() {
        return filterOrder;
    }

    public void setFilterOrder(int filterOrder) {
        this.filterOrder = filterOrder;
    }
}
