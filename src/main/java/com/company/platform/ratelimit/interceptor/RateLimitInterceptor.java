package com.company.platform.ratelimit.interceptor;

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
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * Rate limiting interceptor - runs AFTER DispatcherServlet resolves the handler,
 * so HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE is available for accurate API rule matching.
 * <p>
 * Use this instead of RateLimitFilter when API rules use method+path keys like
 * "[GET /api/v1/users/kycstatus]" - the pattern attribute provides the route template.
 */
public class RateLimitInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(RateLimitInterceptor.class);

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

    public RateLimitInterceptor(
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
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!properties.isEnabled()) {
            log.debug("Rate limiting is disabled, continuing request");
            return true;
        }

        if (shouldSkip(request)) {
            return true;
        }

        try {
            long startMs = System.currentTimeMillis();
            RequestContext ctx = contextExtractor.extract(request);
            log.debug("Request context: {}", ctx);

            RateLimitRule rule = ruleMatcher.findMatchingRule(ctx);
            log.debug("Matched rule: {}", rule);

            String key = keyResolver.resolveKey(rule, ctx);
            log.debug("Resolved key: {}", key);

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

            if (result.isAllowed()) {
                metricsPublisher.recordAllowed(rule.getType());
                return true;
            }

            handleRateLimitExceeded(response, ctx, rule, result);
            // MONITOR mode: allow request despite violation (log/metric only)
            if (properties.getMode() == Mode.MONITOR) {
                return true;
            }
            return false;

        } catch (Exception e) {
            log.error("Error processing rate limit interceptor", e);
            metricsPublisher.recordRedisError(RulePriority.DEFAULT, "unknown");
            response.setHeader(HEADER_RATE_LIMIT_APPLIED, "true");
            if (bucketManager.isFailOpen()) {
                response.setHeader("X-RateLimit-FailOpen", "true");
            }
            return bucketManager.isFailOpen();
        }
    }

    private boolean shouldSkip(HttpServletRequest request) {
        String path = getPathForSkipCheck(request);
        if (path == null) return false;
        path = PathMatcherUtil.normalizePath(path);
        if (properties.getSkip() != null && properties.getSkip().getPaths() != null) {
            if (PathMatcherUtil.shouldSkip(properties.getSkip().getPaths(), path)) {
                log.info("Skipping rate limiting for path: {}", path);
                return true;
            }
        }
        return false;
    }

    private static String getPathForSkipCheck(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) return null;
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            uri = uri.substring(contextPath.length());
        }
        return uri.isEmpty() ? "/" : uri;
    }

    private void handleRateLimitExceeded(HttpServletResponse response, RequestContext ctx,
                                         RateLimitRule rule, BucketManager.ConsumptionResult result) throws IOException {
        Mode mode = properties.getMode();

        if (mode == Mode.MONITOR) {
            log.warn("RATE_LIMIT_MONITOR_VIOLATION clientId={} api={} ip={} userId={} ruleName={} remaining={} retryAfter={}s",
                    ctx.getClientId(), ctx.getApi(), ctx.getIp(), ctx.getUserId(),
                    rule.getType() + ":" + rule.getIdentifier(), result.getRemainingTokens(), result.getRetryAfterSeconds());
            metricsPublisher.recordMonitorViolation(rule.getType());
            metricsPublisher.recordAllowed(rule.getType());
            return;
        }

        log.warn("RATE_LIMIT_BLOCKED clientId={} api={} ip={} userId={} ruleName={} remaining={} retryAfter={}s",
                ctx.getClientId(), ctx.getApi(), ctx.getIp(), ctx.getUserId(),
                rule.getType() + ":" + rule.getIdentifier(), result.getRemainingTokens(), result.getRetryAfterSeconds());
        metricsPublisher.recordBlocked(rule.getType());

        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType("application/json");
        if (result.getRetryAfterSeconds() > 0) {
            response.setHeader(HEADER_RETRY_AFTER, String.valueOf(result.getRetryAfterSeconds()));
        }
        String errorMessage = String.format(
                "{\"error\": \"Rate limit exceeded\", " +
                "\"retryAfter\": %d, " +
                "\"message\": \"Too many requests. Please try again later.\"}",
                result.getRetryAfterSeconds()
        );
        response.getWriter().write(errorMessage);
    }

    private void addRateLimitHeaders(HttpServletResponse response, RateLimitRule rule,
                                    BucketManager.ConsumptionResult result, String key) {
        response.setHeader(HEADER_RATE_LIMIT_APPLIED, "true");
        response.setHeader(HEADER_RATE_LIMIT_LIMIT, String.valueOf(rule.getCapacity()));
        response.setHeader(HEADER_RATE_LIMIT_REMAINING, String.valueOf(result.getRemainingTokens()));
        response.setHeader(HEADER_RATE_LIMIT_RULE, rule.getType() + ":" + (rule.getIdentifier() != null ? rule.getIdentifier() : "default"));
        if (key != null) {
            response.setHeader(HEADER_RATE_LIMIT_KEY, key);
        }
    }

    private static String buildApiName(RequestContext ctx) {
        if (ctx == null) return "unknown";
        String api = ctx.getApi();
        return (api != null && !api.isBlank()) ? api.trim() : "unknown";
    }
}
