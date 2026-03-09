package com.company.platform.ratelimit;

import com.company.platform.ratelimit.bucket.TwoLevelBucketManager;
import com.company.platform.ratelimit.config.RateLimitProperties;
import com.company.platform.ratelimit.interceptor.RateLimitInterceptor;
import com.company.platform.ratelimit.key.RateLimitKeyResolver;
import com.company.platform.ratelimit.metrics.RateLimitMetricsPublisher;
import com.company.platform.ratelimit.newrelic.NewRelicRateLimitHelper;
import com.company.platform.ratelimit.rule.RateLimitRuleMatcher;
import com.company.platform.ratelimit.rule.RequestContextExtractor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers RateLimitInterceptor when spring-webmvc is available.
 * Interceptor runs after handler resolution so BEST_MATCHING_PATTERN_ATTRIBUTE is set.
 */
@Configuration
@ConditionalOnClass(name = "org.springframework.web.servlet.HandlerInterceptor")
@ConditionalOnBean(TwoLevelBucketManager.class)
@ConditionalOnProperty(prefix = "rate-limiting", name = "enabled", havingValue = "true")
public class RateLimitInterceptorAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(RateLimitInterceptorAutoConfiguration.class);

    @Bean
    @ConditionalOnMissingBean(RateLimitInterceptor.class)
    public RateLimitInterceptor rateLimitInterceptor(
            RateLimitProperties properties,
            RequestContextExtractor contextExtractor,
            RateLimitRuleMatcher ruleMatcher,
            RateLimitKeyResolver keyResolver,
            TwoLevelBucketManager twoLevelBucketManager,
            RateLimitMetricsPublisher metricsPublisher,
            @org.springframework.beans.factory.annotation.Autowired(required = false) NewRelicRateLimitHelper newRelicHelper) {
        log.info("Registering RateLimitInterceptor (BEST_MATCHING_PATTERN_ATTRIBUTE available for API rules)");
        return new RateLimitInterceptor(
                properties,
                contextExtractor,
                ruleMatcher,
                keyResolver,
                twoLevelBucketManager,
                metricsPublisher,
                newRelicHelper
        );
    }
}
