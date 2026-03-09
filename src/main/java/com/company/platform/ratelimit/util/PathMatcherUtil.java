package com.company.platform.ratelimit.util;

import java.util.List;

/**
 * Path matching utilities for skip patterns.
 */
public final class PathMatcherUtil {

    private PathMatcherUtil() {
    }

    /**
     * Normalizes path: ensure leading slash, remove trailing slash (except for "/").
     */
    public static String normalizePath(String path) {
        if (path == null || path.isEmpty()) return "/";
        path = path.trim();
        if (!path.startsWith("/")) path = "/" + path;
        if (path.endsWith("/") && path.length() > 1) path = path.substring(0, path.length() - 1);
        return path.isEmpty() ? "/" : path;
    }

    /**
     * Returns true if the request path matches any of the skip patterns.
     * Supports exact match and Ant-style patterns (e.g. /actuator/**).
     */
    public static boolean shouldSkip(List<String> patterns, String path) {
        if (patterns == null || patterns.isEmpty() || path == null) return false;
        String normalized = normalizePath(path);
        for (String pattern : patterns) {
            if (pattern == null) continue;
            String p = normalizePath(pattern);
            if (p.contains("*") || p.contains("?")) {
                if (antMatch(p, normalized)) return true;
            } else if (normalized.equals(p) || normalized.startsWith(p + "/")) {
                return true;
            }
        }
        return false;
    }

    private static boolean antMatch(String pattern, String path) {
        try {
            Class<?> clazz = Class.forName("org.springframework.util.AntPathMatcher");
            Object matcher = clazz.getDeclaredConstructor().newInstance();
            return (Boolean) clazz.getMethod("match", String.class, String.class).invoke(matcher, pattern, path);
        } catch (Exception e) {
            return path.equals(pattern);
        }
    }
}
