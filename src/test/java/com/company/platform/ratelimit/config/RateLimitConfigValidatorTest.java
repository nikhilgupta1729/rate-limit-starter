package com.company.platform.ratelimit.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for RateLimitConfigValidator - Configuration Validation (Fail Fast).
 * 
 * Tests:
 * - capacity <= 0 → exception
 * - refillRate invalid → exception
 * - duplicate rules → exception
 * - enabled=true but no default rule → exception
 * - DEFAULT must be last in priority
 */
@DisplayName("Configuration Validation Tests (Fail Fast)")
class RateLimitConfigValidatorTest {
    
    private RateLimitProperties properties;
    
    @BeforeEach
    void setUp() {
        properties = new RateLimitProperties();
        properties.setEnabled(true);
    }
    
    @Test
    @DisplayName("Should fail when enabled=true but no default rule configured")
    void testFailWhenNoDefaultRule() {
        // Given: Enabled but no default rule
        properties.setEnabled(true);
        properties.setDefaultRule(null);
        setupValidPriority();
        
        // When/Then: Should throw exception
        RateLimitConfigValidator validator = new RateLimitConfigValidator(properties);
        
        IllegalStateException exception = assertThrows(IllegalStateException.class, () -> {
            validator.validate();
        });
        
        assertTrue(exception.getMessage().contains("default"));
        assertTrue(exception.getMessage().contains("not configured"));
    }
    
    @Test
    @DisplayName("Should fail when default rule capacity <= 0")
    void testFailWhenDefaultRuleCapacityInvalid() {
        // Given: Default rule with invalid capacity
        DefaultRuleConfig defaultRule = new DefaultRuleConfig();
        defaultRule.setCapacity(0);  // Invalid
        defaultRule.setRefillRate("10/min");
        properties.setDefaultRule(defaultRule);
        setupValidPriority();
        
        // When/Then: Should throw exception
        RateLimitConfigValidator validator = new RateLimitConfigValidator(properties);
        
        IllegalStateException exception = assertThrows(IllegalStateException.class, () -> {
            validator.validate();
        });
        
        assertTrue(exception.getMessage().contains("capacity"));
        assertTrue(exception.getMessage().contains("greater than 0"));
    }
    
    @Test
    @DisplayName("Should fail when default rule capacity is negative")
    void testFailWhenDefaultRuleCapacityNegative() {
        // Given: Default rule with negative capacity
        DefaultRuleConfig defaultRule = new DefaultRuleConfig();
        defaultRule.setCapacity(-10);  // Invalid
        defaultRule.setRefillRate("10/min");
        properties.setDefaultRule(defaultRule);
        setupValidPriority();
        
        // When/Then: Should throw exception
        RateLimitConfigValidator validator = new RateLimitConfigValidator(properties);
        
        assertThrows(IllegalStateException.class, () -> {
            validator.validate();
        });
    }
    
    @Test
    @DisplayName("Should fail when refillRate has invalid format")
    void testFailWhenRefillRateInvalidFormat() {
        // Given: Default rule with invalid refillRate format
        DefaultRuleConfig defaultRule = new DefaultRuleConfig();
        defaultRule.setCapacity(10);
        defaultRule.setRefillRate("invalid-format");  // Invalid
        properties.setDefaultRule(defaultRule);
        setupValidPriority();
        
        // When/Then: Should throw exception
        RateLimitConfigValidator validator = new RateLimitConfigValidator(properties);
        
        IllegalStateException exception = assertThrows(IllegalStateException.class, () -> {
            validator.validate();
        });
        
        assertTrue(exception.getMessage().contains("refillRate"));
        assertTrue(exception.getMessage().contains("invalid"));
    }
    
    @Test
    @DisplayName("Should fail when refillRate has invalid time unit")
    void testFailWhenRefillRateInvalidTimeUnit() {
        // Given: Default rule with invalid time unit
        DefaultRuleConfig defaultRule = new DefaultRuleConfig();
        defaultRule.setCapacity(10);
        defaultRule.setRefillRate("100/abc");  // Invalid time unit
        properties.setDefaultRule(defaultRule);
        setupValidPriority();
        
        // When/Then: Should throw exception
        RateLimitConfigValidator validator = new RateLimitConfigValidator(properties);
        
        assertThrows(IllegalStateException.class, () -> {
            validator.validate();
        });
    }
    
    @Test
    @DisplayName("Should fail when refillRate token count <= 0")
    void testFailWhenRefillRateTokenCountInvalid() {
        // Given: Default rule with zero token count
        DefaultRuleConfig defaultRule = new DefaultRuleConfig();
        defaultRule.setCapacity(10);
        defaultRule.setRefillRate("0/min");  // Invalid token count
        properties.setDefaultRule(defaultRule);
        setupValidPriority();
        
        // When/Then: Should throw exception
        RateLimitConfigValidator validator = new RateLimitConfigValidator(properties);
        
        assertThrows(IllegalStateException.class, () -> {
            validator.validate();
        });
    }
    
    @Test
    @DisplayName("Should fail when refillRate is null")
    void testFailWhenRefillRateNull() {
        // Given: Default rule with null refillRate
        DefaultRuleConfig defaultRule = new DefaultRuleConfig();
        defaultRule.setCapacity(10);
        defaultRule.setRefillRate(null);  // Invalid
        properties.setDefaultRule(defaultRule);
        setupValidPriority();
        
        // When/Then: Should throw exception
        RateLimitConfigValidator validator = new RateLimitConfigValidator(properties);
        
        assertThrows(IllegalStateException.class, () -> {
            validator.validate();
        });
    }
    
    @Test
    @DisplayName("Should fail when rule priority is empty")
    void testFailWhenRulePriorityEmpty() {
        // Given: Empty rule priority
        setupValidDefaultRule();
        properties.setRulePriority(new ArrayList<>());  // Empty
        
        // When/Then: Should throw exception
        RateLimitConfigValidator validator = new RateLimitConfigValidator(properties);
        
        IllegalStateException exception = assertThrows(IllegalStateException.class, () -> {
            validator.validate();
        });
        
        assertTrue(exception.getMessage().contains("rulePriority"));
        assertTrue(exception.getMessage().contains("empty"));
    }
    
    @Test
    @DisplayName("Should fail when DEFAULT is not last in priority")
    void testFailWhenDefaultNotLast() {
        // Given: DEFAULT not at the end
        setupValidDefaultRule();
        
        List<RulePriority> priorities = new ArrayList<>();
        priorities.add(createPriority("API", 1));
        priorities.add(createPriority("DEFAULT", 2));  // DEFAULT in middle
        priorities.add(createPriority("CLIENT", 3));
        properties.setRulePriority(priorities);
        
        // When/Then: Should throw exception
        RateLimitConfigValidator validator = new RateLimitConfigValidator(properties);
        
        IllegalStateException exception = assertThrows(IllegalStateException.class, () -> {
            validator.validate();
        });
        
        assertTrue(exception.getMessage().contains("DEFAULT"));
        assertTrue(exception.getMessage().contains("last"));
    }
    
    @Test
    @DisplayName("Should fail when DEFAULT is missing from priority")
    void testFailWhenDefaultMissingFromPriority() {
        // Given: No DEFAULT in priority
        setupValidDefaultRule();
        
        List<RulePriority> priorities = new ArrayList<>();
        priorities.add(createPriority("API", 1));
        priorities.add(createPriority("CLIENT", 2));
        priorities.add(createPriority("USER", 3));
        // No DEFAULT
        properties.setRulePriority(priorities);
        
        // When/Then: Should throw exception
        RateLimitConfigValidator validator = new RateLimitConfigValidator(properties);
        
        IllegalStateException exception = assertThrows(IllegalStateException.class, () -> {
            validator.validate();
        });
        
        assertTrue(exception.getMessage().contains("DEFAULT"));
        assertTrue(exception.getMessage().contains("fallback"));
    }
    
    @Test
    @DisplayName("Should fail when duplicate rule types in priority")
    void testFailWhenDuplicateRuleTypes() {
        // Given: Duplicate rule type in priority
        setupValidDefaultRule();
        
        List<RulePriority> priorities = new ArrayList<>();
        priorities.add(createPriority("API", 1));
        priorities.add(createPriority("CLIENT", 2));
        priorities.add(createPriority("API", 3));  // Duplicate
        priorities.add(createPriority("DEFAULT", 4));
        properties.setRulePriority(priorities);
        
        // When/Then: Should throw exception
        RateLimitConfigValidator validator = new RateLimitConfigValidator(properties);
        
        IllegalStateException exception = assertThrows(IllegalStateException.class, () -> {
            validator.validate();
        });
        
        assertTrue(exception.getMessage().contains("Duplicate"));
        assertTrue(exception.getMessage().contains("API"));
    }
    
    @Test
    @DisplayName("Should fail when API rule has invalid capacity")
    void testFailWhenApiRuleInvalidCapacity() {
        // Given: API rule with invalid capacity
        setupValidDefaultRule();
        setupValidPriority();
        
        Map<String, ApiRuleConfig> apis = new HashMap<>();
        ApiRuleConfig apiRule = new ApiRuleConfig();
        apiRule.setCapacity(-5);  // Invalid
        apiRule.setRefillRate("10/min");
        apis.put("/api/test", apiRule);
        properties.setApis(apis);
        
        // When/Then: Should throw exception
        RateLimitConfigValidator validator = new RateLimitConfigValidator(properties);
        
        assertThrows(IllegalStateException.class, () -> {
            validator.validate();
        });
    }
    
    @Test
    @DisplayName("Should fail when client rule has invalid refillRate")
    void testFailWhenClientRuleInvalidRefillRate() {
        // Given: Client rule with invalid refillRate
        setupValidDefaultRule();
        setupValidPriority();
        
        Map<String, GroupRuleConfig> clients = new HashMap<>();
        GroupRuleConfig clientRule = new GroupRuleConfig();
        clientRule.setCapacity(10);
        clientRule.setRefillRate("invalid");  // Invalid
        clients.put("client1", clientRule);
        properties.setClients(clients);
        
        // When/Then: Should throw exception
        RateLimitConfigValidator validator = new RateLimitConfigValidator(properties);
        
        assertThrows(IllegalStateException.class, () -> {
            validator.validate();
        });
    }
    
    @Test
    @DisplayName("Should pass validation with valid configuration")
    void testPassWithValidConfiguration() {
        // Given: Fully valid configuration
        setupValidDefaultRule();
        setupValidPriority();
        
        // Add valid API rule
        Map<String, ApiRuleConfig> apis = new HashMap<>();
        ApiRuleConfig apiRule = new ApiRuleConfig();
        apiRule.setCapacity(10);
        apiRule.setRefillRate("10/min");
        apis.put("/api/test", apiRule);
        properties.setApis(apis);
        
        // Add valid client rule
        Map<String, GroupRuleConfig> clients = new HashMap<>();
        GroupRuleConfig clientRule = new GroupRuleConfig();
        clientRule.setCapacity(20);
        clientRule.setRefillRate("20/min");
        clients.put("client1", clientRule);
        properties.setClients(clients);
        
        // When/Then: Should not throw exception
        RateLimitConfigValidator validator = new RateLimitConfigValidator(properties);
        
        assertDoesNotThrow(() -> {
            validator.validate();
        });
    }
    
    @Test
    @DisplayName("Should skip validation when disabled")
    void testSkipValidationWhenDisabled() {
        // Given: Disabled rate limiting with invalid config
        properties.setEnabled(false);
        properties.setDefaultRule(null);  // Invalid, but should be ignored
        
        // When/Then: Should not throw exception
        RateLimitConfigValidator validator = new RateLimitConfigValidator(properties);
        
        assertDoesNotThrow(() -> {
            validator.validate();
        });
    }
    
    @Test
    @DisplayName("Should accept valid time units: sec, min, hour, day")
    void testAcceptValidTimeUnits() {
        // Given: Default rule with various valid time units
        setupValidPriority();
        
        // Test "sec"
        DefaultRuleConfig rule1 = new DefaultRuleConfig();
        rule1.setCapacity(10);
        rule1.setRefillRate("10/sec");
        properties.setDefaultRule(rule1);
        assertDoesNotThrow(() -> new RateLimitConfigValidator(properties).validate());
        
        // Test "min"
        DefaultRuleConfig rule2 = new DefaultRuleConfig();
        rule2.setCapacity(10);
        rule2.setRefillRate("10/min");
        properties.setDefaultRule(rule2);
        assertDoesNotThrow(() -> new RateLimitConfigValidator(properties).validate());
        
        // Test "hour"
        DefaultRuleConfig rule3 = new DefaultRuleConfig();
        rule3.setCapacity(10);
        rule3.setRefillRate("10/hour");
        properties.setDefaultRule(rule3);
        assertDoesNotThrow(() -> new RateLimitConfigValidator(properties).validate());
        
        // Test "day"
        DefaultRuleConfig rule4 = new DefaultRuleConfig();
        rule4.setCapacity(10);
        rule4.setRefillRate("10/day");
        properties.setDefaultRule(rule4);
        assertDoesNotThrow(() -> new RateLimitConfigValidator(properties).validate());
    }
    
    private void setupValidDefaultRule() {
        DefaultRuleConfig defaultRule = new DefaultRuleConfig();
        defaultRule.setCapacity(100);
        defaultRule.setRefillRate("100/min");
        properties.setDefaultRule(defaultRule);
    }
    
    private void setupValidPriority() {
        List<RulePriority> priorities = new ArrayList<>();
        priorities.add(createPriority("API", 1));
        priorities.add(createPriority("CLIENT", 2));
        priorities.add(createPriority("USER", 3));
        priorities.add(createPriority("IP", 4));
        priorities.add(createPriority("DEFAULT", 5));
        properties.setRulePriority(priorities);
    }
    
    private RulePriority createPriority(String type, int order) {
        RulePriority priority = new RulePriority();
        priority.setType(type);
        priority.setOrder(order);
        return priority;
    }
}
