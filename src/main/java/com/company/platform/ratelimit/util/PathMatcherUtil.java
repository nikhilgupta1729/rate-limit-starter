package com.company.platform.ratelimit.util;

import org.springframework.util.AntPathMatcher;
import org.springframework.util.PathMatcher;

import java.util.List;

/**
 * Utility class for path matching operations.
 * 
 * Provides methods to match API paths against patterns, supporting:
 * - Exact matches: /api/orders
 * - Wildcard matches: /api/*
 * - Deep wildcard matches: /api/**
 * - Path variables: /api/users/{id}
 */
public class PathMatcherUtil {
    
    private static final PathMatcher PATH_MATCHER = new AntPathMatcher();
    
    /**
     * Private constructor to prevent instantiation.
     */
    private PathMatcherUtil() {
    }
    
    /**
     * Checks if a path matches a pattern.
     * 
     * @param pattern the pattern to match against (e.g., /api/*, /api/**)
     * @param path the actual path to check (e.g., /api/orders)
     * @return true if the path matches the pattern
     */
    public static boolean matches(String pattern, String path) {
        if (pattern == null || path == null) {
            return false;
        }
        
        // Exact match
        if (pattern.equals(path)) {
            return true;
        }
        
        // Ant-style pattern match
        return PATH_MATCHER.match(pattern, path);
    }
    
    /**
     * Checks if a path should be skipped based on a list of skip patterns.
     * 
     * @param skipPatterns list of patterns to skip (e.g., /health, /metrics, /actuator/*)
     * @param path the path to check
     * @return true if the path matches any skip pattern
     */
    public static boolean shouldSkip(List<String> skipPatterns, String path) {
        if (skipPatterns == null || skipPatterns.isEmpty() || path == null) {
            return false;
        }
        
        for (String pattern : skipPatterns) {
            if (matches(pattern, path)) {
                return true;
            }
        }
        
        return false;
    }
    
    /**
     * Normalizes a path by removing trailing slashes and converting to lowercase.
     * 
     * @param path the path to normalize
     * @return normalized path
     */
    public static String normalizePath(String path) {
        if (path == null || path.isEmpty()) {
            return path;
        }
        
        // Remove trailing slash
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        
        return path;
    }
    
    /**
     * Extracts the base API path from a full path.
     * 
     * Examples:
     * - /api/orders/123 → /api/orders
     * - /api/users/abc/profile → /api/users
     * 
     * @param path the full path
     * @param depth the depth of segments to keep (e.g., 2 for /api/orders)
     * @return the base path
     */
    public static String extractBasePath(String path, int depth) {
        if (path == null || path.isEmpty()) {
            return path;
        }
        
        String[] segments = path.split("/");
        StringBuilder basePath = new StringBuilder();
        
        int count = 0;
        for (String segment : segments) {
            if (segment.isEmpty()) {
                continue;
            }
            
            basePath.append("/").append(segment);
            count++;
            
            if (count >= depth) {
                break;
            }
        }
        
        return basePath.toString();
    }
}
