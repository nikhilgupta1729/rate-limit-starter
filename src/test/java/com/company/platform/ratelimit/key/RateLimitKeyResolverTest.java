package com.company.platform.ratelimit.key;

import com.company.platform.ratelimit.rule.RateLimitRule;
import com.company.platform.ratelimit.rule.RequestContext;
import com.company.platform.ratelimit.rule.RulePriority;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for RateLimitKeyResolver - Key Generation Logic.
 * 
 * Tests:
 * - Correct key format: serviceName:ruleType:identifier
 * - No key collisions between different rule types
 * - Service name is included
 * - Strategy pattern works correctly
 */
@DisplayName("Key Generation Tests")
class RateLimitKeyResolverTest {
    
    private RateLimitKeyResolver keyResolver;
    private static final String SERVICE_NAME = "test-service";
    
    @BeforeEach
    void setUp() {
        // Create all strategies
        List<RateLimitKeyStrategy> strategies = Arrays.asList(
            new ApiKeyStrategy(),
            new ClientIdKeyStrategy(),
            new UserIdKeyStrategy(),
            new IpKeyStrategy(),
            new DefaultKeyStrategy()
        );
        
        keyResolver = new RateLimitKeyResolver(strategies);
        keyResolver.setServiceName(SERVICE_NAME);
    }
    
    @Test
    @DisplayName("Should generate correct key for USER rule")
    void testUserKeyGeneration() {
        // Given: USER rule and context with user ID
        RateLimitRule rule = new RateLimitRule(
            RulePriority.USER,
            "user123",
            100,
            Duration.ofMinutes(1)
        );
        
        RequestContext ctx = new RequestContext(null, "GET", null, "user123", null);
        
        // When: Resolve key
        String key = keyResolver.resolveKey(rule, ctx);
        
        // Then: Key should be: serviceName:USER:userId
        assertEquals("test-service:USER:user123", key);
    }
    
    @Test
    @DisplayName("Should generate correct key for CLIENT rule")
    void testClientKeyGeneration() {
        // Given: CLIENT rule and context with client ID
        RateLimitRule rule = new RateLimitRule(
            RulePriority.CLIENT,
            "client-abc",
            100,
            Duration.ofMinutes(1)
        );
        
        RequestContext ctx = new RequestContext(null, "GET", "client-abc", null, null);
        
        // When: Resolve key
        String key = keyResolver.resolveKey(rule, ctx);
        
        // Then: Key should be: serviceName:CLIENT:clientId
        assertEquals("test-service:CLIENT:client-abc", key);
    }
    
    @Test
    @DisplayName("Should generate correct key for IP rule")
    void testIpKeyGeneration() {
        // Given: IP rule and context with IP address
        RateLimitRule rule = new RateLimitRule(
            RulePriority.IP,
            "192.168.1.1",
            100,
            Duration.ofMinutes(1)
        );
        
        RequestContext ctx = new RequestContext(null, "GET", null, null, "192.168.1.1");
        
        // When: Resolve key
        String key = keyResolver.resolveKey(rule, ctx);
        
        // Then: Key should be: serviceName:IP:ipAddress
        assertEquals("test-service:IP:192.168.1.1", key);
    }
    
    @Test
    @DisplayName("Should generate correct key for API rule")
    void testApiKeyGeneration() {
        // Given: API rule and context with API path
        RateLimitRule rule = new RateLimitRule(
            RulePriority.API,
            "/api/orders",
            100,
            Duration.ofMinutes(1)
        );
        
        RequestContext ctx = new RequestContext("/api/orders", "GET", null, null, null);
        
        // When: Resolve key
        String key = keyResolver.resolveKey(rule, ctx);
        
        // Then: Key should be: serviceName:API:apiPath
        assertEquals("test-service:API:/api/orders", key);
    }
    
    @Test
    @DisplayName("Should generate correct key for DEFAULT rule")
    void testDefaultKeyGeneration() {
        // Given: DEFAULT rule
        RateLimitRule rule = new RateLimitRule(
            RulePriority.DEFAULT,
            null,
            100,
            Duration.ofMinutes(1)
        );
        
        RequestContext ctx = new RequestContext(null, "GET", null, null, null);
        
        // When: Resolve key
        String key = keyResolver.resolveKey(rule, ctx);
        
        // Then: Key should be: serviceName:DEFAULT:all
        assertEquals("test-service:DEFAULT:all", key);
    }
    
    @Test
    @DisplayName("Should ensure no key collisions between different rule types")
    void testNoKeyCollisions() {
        // Given: Multiple contexts with same identifier value
        String identifier = "test-value";
        
        RequestContext ctx = new RequestContext(identifier, null, identifier, identifier, identifier);
        
        // When: Generate keys for different rule types
        RateLimitRule userRule = new RateLimitRule(RulePriority.USER, identifier, 100, Duration.ofMinutes(1));
        RateLimitRule clientRule = new RateLimitRule(RulePriority.CLIENT, identifier, 100, Duration.ofMinutes(1));
        RateLimitRule ipRule = new RateLimitRule(RulePriority.IP, identifier, 100, Duration.ofMinutes(1));
        RateLimitRule apiRule = new RateLimitRule(RulePriority.API, identifier, 100, Duration.ofMinutes(1));
        
        String userKey = keyResolver.resolveKey(userRule, ctx);
        String clientKey = keyResolver.resolveKey(clientRule, ctx);
        String ipKey = keyResolver.resolveKey(ipRule, ctx);
        String apiKey = keyResolver.resolveKey(apiRule, ctx);
        
        // Then: All keys should be different (no collisions)
        assertEquals("test-service:USER:test-value", userKey);
        assertEquals("test-service:CLIENT:test-value", clientKey);
        assertEquals("test-service:IP:test-value", ipKey);
        assertEquals("test-service:API:test-value", apiKey);
        
        assertNotEquals(userKey, clientKey);
        assertNotEquals(userKey, ipKey);
        assertNotEquals(userKey, apiKey);
        assertNotEquals(clientKey, ipKey);
        assertNotEquals(clientKey, apiKey);
        assertNotEquals(ipKey, apiKey);
    }
    
    @Test
    @DisplayName("Should include service name in all keys")
    void testServiceNameIncluded() {
        // Given: Different service name
        keyResolver.setServiceName("kyc-service");
        
        RateLimitRule rule = new RateLimitRule(
            RulePriority.USER,
            "user123",
            100,
            Duration.ofMinutes(1)
        );
        
        RequestContext ctx = new RequestContext(null, null, null, "user123", null);
        
        // When: Resolve key
        String key = keyResolver.resolveKey(rule, ctx);
        
        // Then: Key should start with service name
        assertTrue(key.startsWith("kyc-service:"));
        assertEquals("kyc-service:USER:user123", key);
    }
    
    @Test
    @DisplayName("Should handle missing identifier gracefully (USER)")
    void testMissingUserIdentifier() {
        // Given: USER rule but no user ID in context
        RateLimitRule rule = new RateLimitRule(
            RulePriority.USER,
            "user123",
            100,
            Duration.ofMinutes(1)
        );
        
        RequestContext ctx = new RequestContext(null, null, null, null, null);
        // No user ID set
        
        // When: Resolve key
        String key = keyResolver.resolveKey(rule, ctx);
        
        // Then: Should use "unknown" as fallback
        assertEquals("test-service:USER:unknown", key);
    }
    
    @Test
    @DisplayName("Should handle missing identifier gracefully (CLIENT)")
    void testMissingClientIdentifier() {
        // Given: CLIENT rule but no client ID in context
        RateLimitRule rule = new RateLimitRule(
            RulePriority.CLIENT,
            "client1",
            100,
            Duration.ofMinutes(1)
        );
        
        RequestContext ctx = new RequestContext(null, null, null, null, null);
        // No client ID set
        
        // When: Resolve key
        String key = keyResolver.resolveKey(rule, ctx);
        
        // Then: Should use "unknown" as fallback
        assertEquals("test-service:CLIENT:unknown", key);
    }
    
    @Test
    @DisplayName("Should handle missing identifier gracefully (IP)")
    void testMissingIpIdentifier() {
        // Given: IP rule but no IP in context
        RateLimitRule rule = new RateLimitRule(
            RulePriority.IP,
            "192.168.1.1",
            100,
            Duration.ofMinutes(1)
        );
        
        RequestContext ctx = new RequestContext(null, null, null, null, null);
        // No IP set
        
        // When: Resolve key
        String key = keyResolver.resolveKey(rule, ctx);
        
        // Then: Should use "unknown" as fallback
        assertEquals("test-service:IP:unknown", key);
    }
    
    @Test
    @DisplayName("Should throw exception when rule is null")
    void testNullRuleThrowsException() {
        // Given: Null rule
        RequestContext ctx = new RequestContext(null, null, null, null, null);
        
        // When/Then: Should throw exception
        assertThrows(IllegalArgumentException.class, () -> {
            keyResolver.resolveKey(null, ctx);
        });
    }
    
    @Test
    @DisplayName("Should throw exception when context is null")
    void testNullContextThrowsException() {
        // Given: Null context
        RateLimitRule rule = new RateLimitRule(
            RulePriority.USER,
            "user123",
            100,
            Duration.ofMinutes(1)
        );
        
        // When/Then: Should throw exception
        assertThrows(IllegalArgumentException.class, () -> {
            keyResolver.resolveKey(rule, null);
        });
    }
    
    @Test
    @DisplayName("Should generate consistent keys for same input")
    void testKeyConsistency() {
        // Given: Same rule and context
        RateLimitRule rule = new RateLimitRule(
            RulePriority.USER,
            "user123",
            100,
            Duration.ofMinutes(1)
        );
        
        RequestContext ctx = new RequestContext(null, null, null, "user123", null);
        
        // When: Resolve key multiple times
        String key1 = keyResolver.resolveKey(rule, ctx);
        String key2 = keyResolver.resolveKey(rule, ctx);
        String key3 = keyResolver.resolveKey(rule, ctx);
        
        // Then: Keys should be identical
        assertEquals(key1, key2);
        assertEquals(key2, key3);
    }
    
    @Test
    @DisplayName("Should handle special characters in identifiers")
    void testSpecialCharactersInIdentifiers() {
        // Given: Identifier with special characters
        String specialId = "user-123_test@example.com";
        
        RateLimitRule rule = new RateLimitRule(
            RulePriority.USER,
            specialId,
            100,
            Duration.ofMinutes(1)
        );
        
        RequestContext ctx = new RequestContext(null, null, null, specialId, null);
        
        // When: Resolve key
        String key = keyResolver.resolveKey(rule, ctx);
        
        // Then: Key should contain the special characters
        assertEquals("test-service:USER:user-123_test@example.com", key);
    }
    
    @Test
    @DisplayName("Should verify key format parts")
    void testKeyFormatParts() {
        // Given: USER rule
        RateLimitRule rule = new RateLimitRule(
            RulePriority.USER,
            "user123",
            100,
            Duration.ofMinutes(1)
        );
        
        RequestContext ctx = new RequestContext(null, null, null, "user123", null);
        
        // When: Resolve key
        String key = keyResolver.resolveKey(rule, ctx);
        
        // Then: Key should have exactly 3 parts separated by colons
        String[] parts = key.split(":");
        assertEquals(3, parts.length);
        assertEquals("test-service", parts[0]); // service name
        assertEquals("USER", parts[1]);          // rule type
        assertEquals("user123", parts[2]);       // identifier
    }
}
