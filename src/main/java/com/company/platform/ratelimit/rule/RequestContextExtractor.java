package com.company.platform.ratelimit.rule;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.servlet.http.HttpServletRequest;

/**
 * Extracts request context information from HTTP requests.
 * Populates RequestContext with API path, method, client ID, user ID, and IP address.
 */
public class RequestContextExtractor {
    
    private static final Logger log = LoggerFactory.getLogger(RequestContextExtractor.class);
    
    // Header names for extracting identifiers
    private static final String CLIENT_ID_HEADER = "X-Client-Id";
    private static final String USER_ID_HEADER = "X-User-Id";
    
    /**
     * Extracts request context from an HTTP request.
     * 
     * @param request the HTTP servlet request
     * @return populated RequestContext
     */
    public RequestContext extract(HttpServletRequest request) {
        if (request == null) {
            log.warn("HttpServletRequest is null, returning empty context");
            return new RequestContext(null, null, null, null, null);
        }
        
        String api = extractApi(request);
        String method = extractMethod(request);
        String clientId = extractClientId(request);
        String userId = extractUserId(request);
        String ip = extractIp(request);
        
        log.debug("Extracted context: api={}, method={}, clientId={}, userId={}, ip={}", 
                api, method, clientId, userId, ip);
        
        return new RequestContext(api, method, clientId, userId, ip);
    }
    
    /**
     * Extracts the API path from the request.
     * Returns the request URI (e.g., "/api/orders", "/api/users/123").
     */
    private String extractApi(HttpServletRequest request) {
        String uri = request.getRequestURI();
        
        // Remove context path if present
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            uri = uri.substring(contextPath.length());
        }
        
        return uri;
    }
    
    /**
     * Extracts the HTTP method from the request.
     * Returns the method (e.g., "GET", "POST", "PUT", "DELETE").
     */
    private String extractMethod(HttpServletRequest request) {
        return request.getMethod();
    }
    
    /**
     * Extracts the client ID from request headers.
     * Looks for "X-Client-Id" header.
     */
    private String extractClientId(HttpServletRequest request) {
        return request.getHeader(CLIENT_ID_HEADER);
    }
    
    /**
     * Extracts the user ID from request headers.
     * Looks for "X-User-Id" header.
     * 
     * In production, this might come from:
     * - JWT token claims
     * - Session attributes
     * - Authentication principal
     */
    private String extractUserId(HttpServletRequest request) {
        return request.getHeader(USER_ID_HEADER);
    }
    
    /**
     * Extracts the IP address from the request.
     * Handles proxies by checking X-Forwarded-For header first.
     */
    private String extractIp(HttpServletRequest request) {
        // Check for proxy headers first
        String ip = request.getHeader("X-Forwarded-For");
        if (ip != null && !ip.isEmpty() && !"unknown".equalsIgnoreCase(ip)) {
            // X-Forwarded-For can contain multiple IPs, take the first one
            int commaIndex = ip.indexOf(',');
            if (commaIndex > 0) {
                ip = ip.substring(0, commaIndex).trim();
            }
            return ip;
        }
        
        // Check other common proxy headers
        ip = request.getHeader("X-Real-IP");
        if (ip != null && !ip.isEmpty() && !"unknown".equalsIgnoreCase(ip)) {
            return ip;
        }
        
        // Fall back to remote address
        return request.getRemoteAddr();
    }
}
