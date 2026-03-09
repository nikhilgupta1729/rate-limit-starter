package com.company.platform.ratelimit.config;

import com.company.platform.ratelimit.interceptor.RateLimitInterceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Registers RateLimitInterceptor when spring-webmvc is available.
 * Interceptor runs AFTER handler resolution, so HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE
 * is set - enabling accurate API rule matching for keys like "[GET /api/v1/users/kycstatus]".
 */
@Configuration
@ConditionalOnWebApplication
@ConditionalOnClass(WebMvcConfigurer.class)
@ConditionalOnProperty(prefix = "rate-limiting", name = "use-interceptor", havingValue = "true", matchIfMissing = true)
@org.springframework.boot.autoconfigure.condition.ConditionalOnBean(RateLimitInterceptor.class)
public class RateLimitWebMvcConfigurer implements WebMvcConfigurer {

    private static final Logger log = LoggerFactory.getLogger(RateLimitWebMvcConfigurer.class);

    private final RateLimitInterceptor rateLimitInterceptor;

    public RateLimitWebMvcConfigurer(RateLimitInterceptor rateLimitInterceptor) {
        this.rateLimitInterceptor = rateLimitInterceptor;
        log.info("Registering RateLimitInterceptor (runs after handler resolution for accurate API rule matching)");
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(rateLimitInterceptor)
                .addPathPatterns("/**")
                .order(0);
    }
}
