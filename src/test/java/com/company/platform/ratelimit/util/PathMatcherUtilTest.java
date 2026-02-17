package com.company.platform.ratelimit.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for PathMatcherUtil - Path Matching and Skip Logic.
 */
@DisplayName("Path Matching Utility Tests")
class PathMatcherUtilTest {
    
    @Test
    @DisplayName("Should match exact paths")
    void testExactPathMatch() {
        assertTrue(PathMatcherUtil.matches("/api/orders", "/api/orders"));
        assertFalse(PathMatcherUtil.matches("/api/orders", "/api/users"));
    }
    
    @Test
    @DisplayName("Should match single-level wildcard")
    void testSingleLevelWildcard() {
        assertTrue(PathMatcherUtil.matches("/api/*", "/api/orders"));
        assertTrue(PathMatcherUtil.matches("/api/*", "/api/users"));
        assertFalse(PathMatcherUtil.matches("/api/*", "/api/v1/orders"));
    }
    
    @Test
    @DisplayName("Should match multi-level wildcard")
    void testMultiLevelWildcard() {
        assertTrue(PathMatcherUtil.matches("/api/**", "/api/orders"));
        assertTrue(PathMatcherUtil.matches("/api/**", "/api/v1/orders"));
        assertTrue(PathMatcherUtil.matches("/api/**", "/api/v1/v2/orders"));
        assertFalse(PathMatcherUtil.matches("/api/**", "/internal/orders"));
    }
    
    @Test
    @DisplayName("Should match path variables")
    void testPathVariables() {
        assertTrue(PathMatcherUtil.matches("/api/users/{id}", "/api/users/123"));
        assertTrue(PathMatcherUtil.matches("/api/users/{id}", "/api/users/abc"));
        assertFalse(PathMatcherUtil.matches("/api/users/{id}", "/api/orders/123"));
    }
    
    @Test
    @DisplayName("Should skip paths based on patterns")
    void testShouldSkipPaths() {
        List<String> skipPatterns = Arrays.asList("/health", "/metrics", "/actuator/*");
        
        assertTrue(PathMatcherUtil.shouldSkip(skipPatterns, "/health"));
        assertTrue(PathMatcherUtil.shouldSkip(skipPatterns, "/metrics"));
        assertTrue(PathMatcherUtil.shouldSkip(skipPatterns, "/actuator/health"));
        assertTrue(PathMatcherUtil.shouldSkip(skipPatterns, "/actuator/prometheus"));
        assertFalse(PathMatcherUtil.shouldSkip(skipPatterns, "/api/orders"));
    }
    
    @Test
    @DisplayName("Should not skip when patterns are empty")
    void testNoSkipWithEmptyPatterns() {
        assertFalse(PathMatcherUtil.shouldSkip(Collections.emptyList(), "/api/orders"));
        assertFalse(PathMatcherUtil.shouldSkip(null, "/api/orders"));
    }
    
    @Test
    @DisplayName("Should normalize paths correctly")
    void testPathNormalization() {
        assertEquals("/api/orders", PathMatcherUtil.normalizePath("/api/orders/"));
        assertEquals("/api/orders", PathMatcherUtil.normalizePath("/api/orders"));
        assertEquals("/", PathMatcherUtil.normalizePath("/"));
        assertNull(PathMatcherUtil.normalizePath(null));
    }
    
    @Test
    @DisplayName("Should extract base path correctly")
    void testExtractBasePath() {
        assertEquals("/api/orders", PathMatcherUtil.extractBasePath("/api/orders/123", 2));
        assertEquals("/api", PathMatcherUtil.extractBasePath("/api/orders/123", 1));
        assertEquals("/api/orders/123", PathMatcherUtil.extractBasePath("/api/orders/123", 3));
    }
    
    @Test
    @DisplayName("Should handle null and empty path matching")
    void testNullAndEmptyPaths() {
        assertFalse(PathMatcherUtil.matches(null, "/api/orders"));
        assertFalse(PathMatcherUtil.matches("/api/orders", null));
        assertFalse(PathMatcherUtil.matches(null, null));
    }
}
