package com.company.platform.ratelimit.filter;

import com.company.platform.ratelimit.bucket.BucketManager;
import com.company.platform.ratelimit.bucket.TwoLevelBucketManager;
import com.company.platform.ratelimit.config.Mode;
import com.company.platform.ratelimit.config.RateLimitProperties;
import com.company.platform.ratelimit.key.RateLimitKeyResolver;
import com.company.platform.ratelimit.metrics.RateLimitMetricsPublisher;
import com.company.platform.ratelimit.newrelic.NewRelicRateLimitHelper;
import com.company.platform.ratelimit.rule.RateLimitRule;
import com.company.platform.ratelimit.rule.RateLimitRuleMatcher;
import com.company.platform.ratelimit.rule.RequestContext;
import com.company.platform.ratelimit.rule.RequestContextExtractor;
import com.company.platform.ratelimit.rule.RulePriority;
import com.company.platform.ratelimit.util.PathMatcherUtil;
import com.newrelic.api.agent.Trace;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * Rate limiting filter - the entry point for rate limiting.
 * 
 * Extends OncePerRequestFilter to ensure it executes once per request.
 * 
 * Flow:
 * 1. Check if disabled → continue
 * 2. Build RequestContext
 * 3. Match rule
 * 4. Resolve key
 * 5. Consume bucket
 * 6. If blocked:
 *    - MONITOR mode → log + metric
 *    - ENFORCE mode → return 429
 *
 * Registered via FilterRegistrationBean in RateLimitAutoConfiguration (order configurable via rate-limiting.filter.order).
 */
public class RateLimitFilter extends OncePerRequestFilter {
    
    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);
    
    private static final String HEADER_RETRY_AFTER = "Retry-After";
    private static final String HEADER_RATE_LIMIT_REMAINING = "X-RateLimit-Remaining";
    private static final String HEADER_RATE_LIMIT_LIMIT = "X-RateLimit-Limit";
    private static final String HEADER_RATE_LIMIT_KEY = "X-RateLimit-Key";
    private static final String HEADER_RATE_LIMIT_RULE = "X-RateLimit-Rule";
    private static final String HEADER_RATE_LIMIT_APPLIED = "X-RateLimit-Applied";
    
    private final RateLimitProperties properties;
    private final RequestContextExtractor contextExtractor;
    private final RateLimitRuleMatcher ruleMatcher;
    private final RateLimitKeyResolver keyResolver;
    private final TwoLevelBucketManager bucketManager;
    private final RateLimitMetricsPublisher metricsPublisher;
    private final NewRelicRateLimitHelper newRelicHelper;
    
    public RateLimitFilter(
            RateLimitProperties properties,
            RequestContextExtractor contextExtractor,
            RateLimitRuleMatcher ruleMatcher,
            RateLimitKeyResolver keyResolver,
            TwoLevelBucketManager bucketManager,
            RateLimitMetricsPublisher metricsPublisher,
            NewRelicRateLimitHelper newRelicHelper) {
        this.properties = properties;
        this.contextExtractor = contextExtractor;
        this.ruleMatcher = ruleMatcher;
        this.keyResolver = keyResolver;
        this.bucketManager = bucketManager;
        this.metricsPublisher = metricsPublisher;
        this.newRelicHelper = newRelicHelper != null ? newRelicHelper : new NewRelicRateLimitHelper();
    }
    
    @Trace(dispatcher = true)
    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        
        // Step 1: Check if disabled
        if (!properties.isEnabled()) {
            log.debug("Rate limiting is disabled, continuing request");
            filterChain.doFilter(request, response);
            return;
        }
        
        try {
            long startMs = System.currentTimeMillis();
            // Step 2: Build RequestContext
            RequestContext ctx = contextExtractor.extract(request);
            log.debug("Request context: {}", ctx);

            // Step 3: Match rule
            RateLimitRule rule = ruleMatcher.findMatchingRule(ctx);
            log.debug("Matched rule: {}", rule);
            
            // Step 4: Resolve key
            String key = keyResolver.resolveKey(rule, ctx);
            log.debug("Resolved key: {}", key);
            
            // Step 5: Consume bucket
            BucketManager.ConsumptionResult result = bucketManager.tryConsume(key, rule);
            log.debug("Consumption result: {}", result);
            
            long elapsedMs = System.currentTimeMillis() - startMs;
            addRateLimitHeaders(response, rule, result, key);
            
            String apiName = buildApiName(ctx);
            String modeStr = properties.getMode().name();
            String status = result.isAllowed()
                    ? NewRelicRateLimitHelper.STATUS_PASSED
                    : (properties.getMode() == Mode.MONITOR
                            ? NewRelicRateLimitHelper.STATUS_VIOLATION_MONITOR
                            : NewRelicRateLimitHelper.STATUS_BLOCKED);
            newRelicHelper.recordRateLimitEvent(status, modeStr, apiName, ctx, rule, result, elapsedMs);
            
            if (log.isInfoEnabled()) {
                log.info("Rate limit applied: key={} remaining={} allowed={}", key, result.getRemainingTokens(), result.isAllowed());
            }
            
            // Step 6: Handle result
            if (result.isAllowed()) {
                // Request is allowed
                metricsPublisher.recordAllowed(rule.getType());
                filterChain.doFilter(request, response);
            } else {
                // Rate limit exceeded
                handleRateLimitExceeded(request, response, filterChain, ctx, rule, result);
            }
            
        } catch (Exception e) {
            log.error("Error processing rate limit filter", e);
            
            // Record Redis error metric
            metricsPublisher.recordRedisError(RulePriority.DEFAULT, "unknown");
            
            // So client can see filter ran even when we allow (fail-open)
            response.setHeader(HEADER_RATE_LIMIT_APPLIED, "true");
            if (bucketManager.isFailOpen()) {
                response.setHeader("X-RateLimit-FailOpen", "true");
            }
            
            // Fail-open or fail-closed based on configuration
            if (bucketManager.isFailOpen()) {
                log.warn("Fail-open mode: Allowing request despite error");
                filterChain.doFilter(request, response);
            } else {
                log.warn("Fail-closed mode: Blocking request due to error");
                response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
                response.getWriter().write("{\"error\": \"Rate limiting service unavailable\"}");
            }
        }
    }
    
    /**
     * Handles rate limit exceeded scenario based on mode (MONITOR or ENFORCE).
     */
    private void handleRateLimitExceeded(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain,
            RequestContext ctx,
            RateLimitRule rule,
            BucketManager.ConsumptionResult result) throws IOException, ServletException {
        
        Mode mode = properties.getMode();
        
        if (mode == Mode.MONITOR) {
            // MONITOR mode: Log + metric, but allow request
            log.warn("RATE_LIMIT_MONITOR_VIOLATION clientId={} api={} ip={} userId={} ruleName={} remaining={} retryAfter={}s",
                    ctx.getClientId(), ctx.getApi(), ctx.getIp(), ctx.getUserId(),
                    rule.getType() + ":" + rule.getIdentifier(), result.getRemainingTokens(), result.getRetryAfterSeconds());
            
            // Record both monitor violation AND allowed (since we're allowing it)
            metricsPublisher.recordMonitorViolation(rule.getType());
            metricsPublisher.recordAllowed(rule.getType());
            
            // Allow request to continue in monitor mode by continuing filter chain
            filterChain.doFilter(request, response);
            
        } else {
            // ENFORCE mode: Block request with 429
            log.warn("RATE_LIMIT_BLOCKED clientId={} api={} ip={} userId={} ruleName={} remaining={} retryAfter={}s",
                    ctx.getClientId(), ctx.getApi(), ctx.getIp(), ctx.getUserId(),
                    rule.getType() + ":" + rule.getIdentifier(), result.getRemainingTokens(), result.getRetryAfterSeconds());
            
            metricsPublisher.recordBlocked(rule.getType());
            
            // Set 429 status
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType("application/json");
            
            // Add Retry-After header
            if (result.getRetryAfterSeconds() > 0) {
                response.setHeader(HEADER_RETRY_AFTER, String.valueOf(result.getRetryAfterSeconds()));
            }
            
            // Write error response
            String errorMessage = String.format(
                    "{\"error\": \"Rate limit exceeded\", " +
                    "\"retryAfter\": %d, " +
                    "\"message\": \"Too many requests. Please try again later.\"}",
                    result.getRetryAfterSeconds()
            );
            response.getWriter().write(errorMessage);
        }
    }
    
    /**
     * Adds rate limit headers to the response.
     */
    private void addRateLimitHeaders(
            HttpServletResponse response,
            RateLimitRule rule,
            BucketManager.ConsumptionResult result,
            String key) {
        
        response.setHeader(HEADER_RATE_LIMIT_APPLIED, "true");
        response.setHeader(HEADER_RATE_LIMIT_LIMIT, String.valueOf(rule.getCapacity()));
        response.setHeader(HEADER_RATE_LIMIT_REMAINING, String.valueOf(result.getRemainingTokens()));
        response.setHeader(HEADER_RATE_LIMIT_RULE, rule.getType() + ":" + (rule.getIdentifier() != null ? rule.getIdentifier() : "default"));
        if (key != null) {
            response.setHeader(HEADER_RATE_LIMIT_KEY, key);
        }
    }
    
    /** Build API identifier for New Relic. api already stores "METHOD path" (e.g. GET /api/v1/users/kycstatus). */
    private static String buildApiName(RequestContext ctx) {
        if (ctx == null) return "unknown";
        String api = ctx.getApi();
        return (api != null && !api.isBlank()) ? api.trim() : "unknown";
    }
    
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) throws ServletException {
        String path = getPathForSkipCheck(request);
        if (path == null) {
            return false;
        }
        path = PathMatcherUtil.normalizePath(path);
        if (properties.getSkip() != null && properties.getSkip().getPaths() != null) {
            boolean shouldSkip = PathMatcherUtil.shouldSkip(properties.getSkip().getPaths(), path);
            if (shouldSkip) {
                log.info("Skipping rate limiting for path: {}", path);
                return true;
            }
        }
        return false;
    }

    /**
     * Gets the request path used for skip-pattern matching. Strips context path so that
     * patterns like /actuator/health work whether or not the app is deployed with a context path.
     */
    private static String getPathForSkipCheck(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) return null;
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            uri = uri.substring(contextPath.length());
        }
        return uri.isEmpty() ? "/" : uri;
    }
}
