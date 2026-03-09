package com.company.platform.ratelimit.rule;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.servlet.HandlerMapping;

import javax.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts request context information from HTTP requests.
 * Populates RequestContext with API path, method, client ID, user ID, and IP address.
 * <p>
 * Client identity: (1) X-Client-Id header, (2) JWT Bearer client_id or azp claim when present.
 * JWT is read from SecurityContext (JwtAuthenticationToken) or, when that is not available
 * (e.g. Acko resource-server-auth, Keycloak adapter), from the Authorization Bearer header.
 * If no client is identified, clientId is null and rule matching falls through to next
 * priority (API, IP, DEFAULT) as before.
 */
public class RequestContextExtractor {

    private static final Logger log = LoggerFactory.getLogger(RequestContextExtractor.class);

    private static final String CLIENT_ID_HEADER = "X-Client-Id";
    private static final String USER_ID_HEADER = "X-User-Id";
    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final Pattern CLIENT_ID_CLAIM = Pattern.compile("\"client_id\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern AZP_CLAIM = Pattern.compile("\"azp\"\\s*:\\s*\"([^\"]+)\"");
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

        String method = extractMethod(request);
        String api = extractApi(request, method);
        String clientId = resolveClientId(request);
        String userId = extractUserId(request);
        String ip = extractIp(request);

        log.debug("Extracted context: api={}, method={}, clientId={}, userId={}, ip={}",
                api, method, clientId, userId, ip);

        return new RequestContext(api, method, clientId, userId, ip);
    }

    /**
     * Resolves client identity for rate limiting.
     * (1) X-Client-Id header, (2) JWT Bearer client_id or azp claim.
     * If neither is present, returns null so rule matcher falls through to API → IP → DEFAULT.
     *
     * @param request the HTTP request
     * @return client id or null when not identified
     */
    public String resolveClientId(HttpServletRequest request) {
        if (request == null) {
            return null;
        }

        // 1) X-Client-Id header (explicit override)
        String headerClientId = request.getHeader(CLIENT_ID_HEADER);
        if (headerClientId != null && !headerClientId.isBlank()) {
            return headerClientId.trim();
        }

        // 2) SecurityContext JWT (JwtAuthenticationToken) when Spring Security OAuth2 Resource Server is used
        String jwtClientId = getClientIdFromJwt();
        if (jwtClientId != null && !jwtClientId.isBlank()) {
            return jwtClientId.trim();
        }

        // 3) Fallback: parse Bearer token from Authorization header (for Acko resource-server-auth, Keycloak adapter, etc.)
        String bearerClientId = getClientIdFromBearerToken(request);
        if (bearerClientId != null && !bearerClientId.isBlank()) {
            return bearerClientId.trim();
        }

        return null;
    }

    /**
     * Fallback when SecurityContext does not have JwtAuthenticationToken.
     * Parses JWT from Authorization: Bearer &lt;token&gt; and extracts client_id or azp from payload.
     * Works with Acko resource-server-auth, Keycloak, and any auth that uses Bearer JWT.
     */
    private static String getClientIdFromBearerToken(HttpServletRequest request) {
        if (request == null) return null;
        String auth = request.getHeader(AUTHORIZATION_HEADER);
        if (auth == null || !auth.startsWith(BEARER_PREFIX)) return null;

        String token = auth.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) return null;

        // JWT format: header.payload.signature
        int dot1 = token.indexOf('.');
        int dot2 = token.indexOf('.', dot1 + 1);
        if (dot1 <= 0 || dot2 <= dot1) return null;

        String payloadB64 = token.substring(dot1 + 1, dot2);
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(payloadB64);
            if (decoded == null || decoded.length == 0) return null;
            String payload = new String(decoded, StandardCharsets.UTF_8);

            // Prefer client_id, fallback to azp (Keycloak/OIDC)
            Matcher clientIdMatcher = CLIENT_ID_CLAIM.matcher(payload);
            if (clientIdMatcher.find()) {
                String value = clientIdMatcher.group(1);
                if (value != null && !value.isBlank()) {
                    log.debug("Extracted client_id from Bearer JWT payload: {}", value);
                    return value;
                }
            }
            Matcher azpMatcher = AZP_CLAIM.matcher(payload);
            if (azpMatcher.find()) {
                String value = azpMatcher.group(1);
                if (value != null && !value.isBlank()) {
                    log.debug("Extracted azp from Bearer JWT payload: {}", value);
                    return value;
                }
            }
        } catch (IllegalArgumentException e) {
            log.debug("Could not decode Bearer JWT payload: {}", e.getMessage());
        }
        return null;
    }

    /**
     * Attempts to read client identifier from the current SecurityContext's JWT (Bearer token).
     * Tries client_id first, then azp (authorized party) for Keycloak/OIDC compatibility.
     * Uses reflection so the starter does not require Spring Security OAuth2 as a dependency.
     */
    private static String getClientIdFromJwt() {
        try {
            Class<?> securityContextHolderClass = Class.forName("org.springframework.security.core.context.SecurityContextHolder");
            Object context = securityContextHolderClass.getMethod("getContext").invoke(null);
            if (context == null) return null;

            Object authentication = context.getClass().getMethod("getAuthentication").invoke(context);
            if (authentication == null) return null;

            Class<?> jwtAuthClass = Class.forName("org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken");
            if (!jwtAuthClass.isInstance(authentication)) {
                log.debug("JWT client resolution skipped: Authentication is {} (expected JwtAuthenticationToken)",
                        authentication.getClass().getName());
                return null;
            }

            Object jwt = authentication.getClass().getMethod("getToken").invoke(authentication);
            if (jwt == null) return null;

            String clientId = getJwtClaimAsString(jwt, "client_id");
            if (clientId != null && !clientId.isBlank()) return clientId;

            String azp = getJwtClaimAsString(jwt, "azp");
            if (azp != null && !azp.isBlank()) return azp;

            log.debug("JWT has neither client_id nor azp claim");
            return null;
        } catch (ClassNotFoundException e) {
            log.trace("Spring Security OAuth2 not on classpath, skipping JWT client resolution");
            return null;
        } catch (Exception e) {
            log.debug("Could not read client from JWT: {}", e.getMessage());
            return null;
        }
    }

    private static String getJwtClaimAsString(Object jwt, String claimName) {
        try {
            Object claim = jwt.getClass().getMethod("getClaimAsString", String.class).invoke(jwt, claimName);
            return claim instanceof String ? (String) claim : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Extracts the API identifier for rate limit rule matching.
     * Uses HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE when available (set by DispatcherServlet
     * after handler resolution), so route patterns like /api/v1/users/{id} match config keys.
     * Fallback to request URI when attribute is null (e.g. Filter runs before DispatcherServlet).
     * <p>
     * Returns "METHOD path" (e.g. "GET /api/v1/users/kycstatus") for matching YAML keys
     * that use bracket notation: "[GET /api/v1/users/kycstatus]".
     */
    private String extractApi(HttpServletRequest request, String method) {
        String path = null;
        Object patternAttr = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (patternAttr instanceof String) {
            path = (String) patternAttr;
            log.debug("Using BEST_MATCHING_PATTERN_ATTRIBUTE: {}", path);
        }
        if (path == null || path.isEmpty()) {
            path = request.getRequestURI();
            if (path != null) {
                String contextPath = request.getContextPath();
                if (contextPath != null && !contextPath.isEmpty() && path.startsWith(contextPath)) {
                    path = path.substring(contextPath.length());
                }
            }
            log.debug("Fallback to request URI (pattern attribute null): {}", path);
        }
        path = normalizeApiPath(path);
        return (method != null ? method : "").trim() + " " + (path != null ? path : "").trim();
    }

    /**
     * Normalizes path: trim, remove trailing slash, strip query string.
     */
    private static String normalizeApiPath(String path) {
        if (path == null || path.isEmpty()) return "";
        path = path.trim();
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q).trim();
        if (path.endsWith("/") && path.length() > 1) path = path.substring(0, path.length() - 1);
        return path;
    }

    /**
     * Extracts the HTTP method from the request.
     */
    private String extractMethod(HttpServletRequest request) {
        return request.getMethod() != null ? request.getMethod() : "";
    }

    /**
     * Extracts the user ID from request headers (X-User-Id).
     * Not used for client resolution; kept for rule matching only.
     */
    private String extractUserId(HttpServletRequest request) {
        return request.getHeader(USER_ID_HEADER);
    }

    /**
     * Extracts the IP address from the request.
     * Handles proxies by checking X-Forwarded-For header first.
     */
    private String extractIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip != null && !ip.isEmpty() && !"unknown".equalsIgnoreCase(ip)) {
            int commaIndex = ip.indexOf(',');
            if (commaIndex > 0) {
                ip = ip.substring(0, commaIndex).trim();
            }
            return ip;
        }

        ip = request.getHeader("X-Real-IP");
        if (ip != null && !ip.isEmpty() && !"unknown".equalsIgnoreCase(ip)) {
            return ip;
        }

        String remote = request.getRemoteAddr();
        return remote != null ? remote : "";
    }
}
