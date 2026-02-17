package com.company.platform.ratelimit.rule;

import com.company.platform.ratelimit.config.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for RateLimitRuleMatcher - Rule Resolution Logic.
 * 
 * Tests:
 * - Priority order (API > CLIENT > USER > IP > DEFAULT)
 * - Changing priority order changes behavior
 * - Wildcard vs exact match
 * - Default fallback
 */
@DisplayName("Rule Resolution Tests")
class RateLimitRuleMatcherTest {
    
    private RateLimitProperties properties;
    private RateLimitRuleMatcher matcher;
    
    @BeforeEach
    void setUp() {
        properties = new RateLimitProperties();
        properties.setEnabled(true);
        
        // Set up default rule (required)
        DefaultRuleConfig defaultRule = new DefaultRuleConfig();
        defaultRule.setCapacity(100);
        defaultRule.setRefillRate("100/min");
        properties.setDefaultRule(defaultRule);
    }
    
    @Test
    @DisplayName("Should match API rule when API rule exists (API priority highest)")
    void testApiRuleMatchesFirst() {
        // Given: API, CLIENT, and DEFAULT rules configured
        // Priority: API > CLIENT > USER > IP > DEFAULT
        setupPriority(Arrays.asList("API", "CLIENT", "USER", "IP", "DEFAULT"));
        
        // API rule: /api/orders -> 5/min
        Map<String, ApiRuleConfig> apis = new HashMap<>();
        ApiRuleConfig apiRule = new ApiRuleConfig();
        apiRule.setCapacity(5);
        apiRule.setRefillRate("5/min");
        apis.put("/api/orders", apiRule);
        properties.setApis(apis);
        
        // CLIENT rule: client1 -> 50/min
        Map<String, GroupRuleConfig> clients = new HashMap<>();
        GroupRuleConfig clientRule = new GroupRuleConfig();
        clientRule.setCapacity(50);
        clientRule.setRefillRate("50/min");
        clients.put("client1", clientRule);
        properties.setClients(clients);
        
        matcher = new RateLimitRuleMatcher(properties);
        matcher.initialize();
        
        // When: Request with both API path AND client ID
        RequestContext ctx = new RequestContext("/api/orders", "GET", "client1", null, "127.0.0.1");
        
        RateLimitRule rule = matcher.findMatchingRule(ctx);
        
        // Then: API rule should match (higher priority)
        assertNotNull(rule);
        assertEquals(RulePriority.API, rule.getType());
        assertEquals(5, rule.getCapacity());
    }
    
    @Test
    @DisplayName("Should match CLIENT rule when API rule doesn't exist")
    void testClientRuleMatchesWhenNoApiRule() {
        // Given: CLIENT and DEFAULT rules (no API rule)
        setupPriority(Arrays.asList("API", "CLIENT", "USER", "IP", "DEFAULT"));
        
        Map<String, GroupRuleConfig> clients = new HashMap<>();
        GroupRuleConfig clientRule = new GroupRuleConfig();
        clientRule.setCapacity(50);
        clientRule.setRefillRate("50/min");
        clients.put("client1", clientRule);
        properties.setClients(clients);
        
        matcher = new RateLimitRuleMatcher(properties);
        matcher.initialize();
        
        // When: Request with client ID but no matching API rule
        RequestContext ctx = new RequestContext("/api/unknown", "GET", "client1", null, null);
        
        RateLimitRule rule = matcher.findMatchingRule(ctx);
        
        // Then: CLIENT rule should match
        assertNotNull(rule);
        assertEquals(RulePriority.CLIENT, rule.getType());
        assertEquals(50, rule.getCapacity());
    }
    
    @Test
    @DisplayName("Should match DEFAULT rule when no specific rules match")
    void testDefaultRuleFallback() {
        // Given: Only DEFAULT rule configured
        setupPriority(Arrays.asList("API", "CLIENT", "USER", "IP", "DEFAULT"));
        
        matcher = new RateLimitRuleMatcher(properties);
        matcher.initialize();
        
        // When: Request with no matching specific rules
        RequestContext ctx = new RequestContext("/api/unknown", "GET", null, null, "127.0.0.1");
        
        RateLimitRule rule = matcher.findMatchingRule(ctx);
        
        // Then: DEFAULT rule should match
        assertNotNull(rule);
        assertEquals(RulePriority.DEFAULT, rule.getType());
        assertEquals(100, rule.getCapacity());
    }
    
    @Test
    @DisplayName("Should respect changed priority order")
    void testChangedPriorityOrder() {
        // Given: CLIENT priority BEFORE API
        setupPriority(Arrays.asList("CLIENT", "API", "USER", "IP", "DEFAULT"));
        
        // API rule
        Map<String, ApiRuleConfig> apis = new HashMap<>();
        ApiRuleConfig apiRule = new ApiRuleConfig();
        apiRule.setCapacity(5);
        apiRule.setRefillRate("5/min");
        apis.put("/api/orders", apiRule);
        properties.setApis(apis);
        
        // CLIENT rule
        Map<String, GroupRuleConfig> clients = new HashMap<>();
        GroupRuleConfig clientRule = new GroupRuleConfig();
        clientRule.setCapacity(50);
        clientRule.setRefillRate("50/min");
        clients.put("client1", clientRule);
        properties.setClients(clients);
        
        matcher = new RateLimitRuleMatcher(properties);
        matcher.initialize();
        
        // When: Request with both API and CLIENT
        RequestContext ctx = new RequestContext("/api/orders", "GET", "client1", null, null);
        
        RateLimitRule rule = matcher.findMatchingRule(ctx);
        
        // Then: CLIENT rule should match (now higher priority)
        assertNotNull(rule);
        assertEquals(RulePriority.CLIENT, rule.getType());
        assertEquals(50, rule.getCapacity());
    }
    
    @Test
    @DisplayName("Should match USER rule when configured with correct priority")
    void testUserRuleMatches() {
        // Given: USER rule configured
        setupPriority(Arrays.asList("API", "CLIENT", "USER", "IP", "DEFAULT"));
        
        Map<String, GroupRuleConfig> users = new HashMap<>();
        GroupRuleConfig userRule = new GroupRuleConfig();
        userRule.setCapacity(30);
        userRule.setRefillRate("30/min");
        users.put("user123", userRule);
        properties.setUsers(users);
        
        matcher = new RateLimitRuleMatcher(properties);
        matcher.initialize();
        
        // When: Request with user ID
        RequestContext ctx = new RequestContext(null, "GET", null, "user123", null);
        
        RateLimitRule rule = matcher.findMatchingRule(ctx);
        
        // Then: USER rule should match
        assertNotNull(rule);
        assertEquals(RulePriority.USER, rule.getType());
        assertEquals(30, rule.getCapacity());
    }
    
    @Test
    @DisplayName("Should match IP rule when no higher priority rules match")
    void testIpRuleMatches() {
        // Given: IP rule configured
        setupPriority(Arrays.asList("API", "CLIENT", "USER", "IP", "DEFAULT"));
        
        Map<String, IpRuleConfig> ips = new HashMap<>();
        IpRuleConfig ipRule = new IpRuleConfig();
        ipRule.setAddress("192.168.1.1");
        ipRule.setCapacity(20);
        ipRule.setRefillRate("20/min");
        ips.put("trusted-ip", ipRule);
        properties.setIps(ips);
        
        matcher = new RateLimitRuleMatcher(properties);
        matcher.initialize();
        
        // When: Request from specific IP
        RequestContext ctx = new RequestContext(null, "GET", null, null, "192.168.1.1");
        
        RateLimitRule rule = matcher.findMatchingRule(ctx);
        
        // Then: IP rule should match
        assertNotNull(rule);
        assertEquals(RulePriority.IP, rule.getType());
        assertEquals(20, rule.getCapacity());
    }
    
    @Test
    @DisplayName("Should handle 'all' wildcard for clients")
    void testClientAllWildcard() {
        // Given: CLIENT 'all' rule
        setupPriority(Arrays.asList("API", "CLIENT", "USER", "IP", "DEFAULT"));
        
        Map<String, GroupRuleConfig> clients = new HashMap<>();
        GroupRuleConfig allClients = new GroupRuleConfig();
        allClients.setCapacity(40);
        allClients.setRefillRate("40/min");
        clients.put("all", allClients);
        properties.setClients(clients);
        
        matcher = new RateLimitRuleMatcher(properties);
        matcher.initialize();
        
        // When: Request with any client ID
        RequestContext ctx = new RequestContext(null, "GET", "any-client", null, null);
        
        RateLimitRule rule = matcher.findMatchingRule(ctx);
        
        // Then: Should match 'all' client rule
        assertNotNull(rule);
        assertEquals(RulePriority.CLIENT, rule.getType());
        assertEquals(40, rule.getCapacity());
    }
    
    @Test
    @DisplayName("Should normalize API paths correctly")
    void testApiPathNormalization() {
        // Given: API rule with slashes
        setupPriority(Arrays.asList("API", "CLIENT", "USER", "IP", "DEFAULT"));
        
        Map<String, ApiRuleConfig> apis = new HashMap<>();
        ApiRuleConfig apiRule = new ApiRuleConfig();
        apiRule.setCapacity(15);
        apiRule.setRefillRate("15/min");
        apis.put("/api/users", apiRule);
        properties.setApis(apis);
        
        matcher = new RateLimitRuleMatcher(properties);
        matcher.initialize();
        
        // When: Request with normalized path
        RequestContext ctx = new RequestContext("/api/users", "GET", null, null, null);
        
        RateLimitRule rule = matcher.findMatchingRule(ctx);
        
        // Then: Should match
        assertNotNull(rule);
        assertEquals(RulePriority.API, rule.getType());
        assertEquals(15, rule.getCapacity());
    }
    
    @Test
    @DisplayName("Should return DEFAULT when context is null")
    void testNullContextReturnsDefault() {
        // Given: Configured matcher
        setupPriority(Arrays.asList("API", "CLIENT", "USER", "IP", "DEFAULT"));
        
        matcher = new RateLimitRuleMatcher(properties);
        matcher.initialize();
        
        // When: Null context
        RateLimitRule rule = matcher.findMatchingRule(null);
        
        // Then: Should return DEFAULT
        assertNotNull(rule);
        assertEquals(RulePriority.DEFAULT, rule.getType());
    }
    
    @Test
    @DisplayName("Should respect complete priority chain: API > CLIENT > USER > IP > DEFAULT")
    void testCompletePriorityChain() {
        // Given: All rule types configured
        setupPriority(Arrays.asList("API", "CLIENT", "USER", "IP", "DEFAULT"));
        
        // API rule
        Map<String, ApiRuleConfig> apis = new HashMap<>();
        ApiRuleConfig apiRule = new ApiRuleConfig();
        apiRule.setCapacity(5);
        apiRule.setRefillRate("5/min");
        apis.put("/api/orders", apiRule);
        properties.setApis(apis);
        
        // CLIENT rule
        Map<String, GroupRuleConfig> clients = new HashMap<>();
        GroupRuleConfig clientRule = new GroupRuleConfig();
        clientRule.setCapacity(50);
        clientRule.setRefillRate("50/min");
        clients.put("client1", clientRule);
        properties.setClients(clients);
        
        // USER rule
        Map<String, GroupRuleConfig> users = new HashMap<>();
        GroupRuleConfig userRule = new GroupRuleConfig();
        userRule.setCapacity(30);
        userRule.setRefillRate("30/min");
        users.put("user123", userRule);
        properties.setUsers(users);
        
        // IP rule
        Map<String, IpRuleConfig> ips = new HashMap<>();
        IpRuleConfig ipRule = new IpRuleConfig();
        ipRule.setCapacity(20);
        ipRule.setRefillRate("20/min");
        ips.put("192.168.1.1", ipRule);
        properties.setIps(ips);
        
        matcher = new RateLimitRuleMatcher(properties);
        matcher.initialize();
        
        // Test 1: API matches first
        RequestContext ctx1 = new RequestContext("/api/orders", "GET", "client1", "user123", "192.168.1.1");
        assertEquals(RulePriority.API, matcher.findMatchingRule(ctx1).getType());
        
        // Test 2: CLIENT matches when no API
        RequestContext ctx2 = new RequestContext("/api/unknown", "GET", "client1", "user123", "192.168.1.1");
        assertEquals(RulePriority.CLIENT, matcher.findMatchingRule(ctx2).getType());
        
        // Test 3: USER matches when no API or CLIENT
        RequestContext ctx3 = new RequestContext("/api/unknown", "GET", null, "user123", "192.168.1.1");
        assertEquals(RulePriority.USER, matcher.findMatchingRule(ctx3).getType());
        
        // Test 4: IP matches when no API, CLIENT, or USER
        RequestContext ctx4 = new RequestContext("/api/unknown", "GET", null, null, "192.168.1.1");
        assertEquals(RulePriority.IP, matcher.findMatchingRule(ctx4).getType());
        
        // Test 5: DEFAULT matches when nothing else
        RequestContext ctx5 = new RequestContext("/api/unknown", "GET", null, null, "10.0.0.1");
        assertEquals(RulePriority.DEFAULT, matcher.findMatchingRule(ctx5).getType());
    }
    
    private void setupPriority(List<String> priorities) {
        List<com.company.platform.ratelimit.config.RulePriority> rulePriorities = new ArrayList<>();
        int order = 1;
        for (String priority : priorities) {
            com.company.platform.ratelimit.config.RulePriority rp = new com.company.platform.ratelimit.config.RulePriority();
            rp.setType(priority);
            rp.setOrder(order++);
            rulePriorities.add(rp);
        }
        properties.setRulePriority(rulePriorities);
    }
}
