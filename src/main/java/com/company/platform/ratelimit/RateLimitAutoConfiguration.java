package com.company.platform.ratelimit;

import com.company.platform.ratelimit.bucket.BucketConfigurationFactory;
import com.company.platform.ratelimit.bucket.BucketManager;
import com.company.platform.ratelimit.bucket.TwoLevelBucketManager;
import com.company.platform.ratelimit.config.RateLimitConfigValidator;
import com.company.platform.ratelimit.config.RateLimitProperties;
import com.company.platform.ratelimit.filter.RateLimitFilter;
import com.company.platform.ratelimit.key.*;
import com.company.platform.ratelimit.metrics.RateLimitMetricsPublisher;
import com.company.platform.ratelimit.rule.RateLimitRuleMatcher;
import com.company.platform.ratelimit.rule.RequestContextExtractor;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Production-ready auto-configuration for rate limiting.
 * 
 * Design Principles:
 * - NO component scanning (@Component annotations)
 * - ALL beans declared explicitly via @Bean
 * - Safe failure handling (no crash if ProxyManager missing)
 * - Opt-in activation (explicit enable required)
 * - Minimal dependencies (no heavy starters)
 * 
 * Requirements from host application:
 * 1. Must provide ProxyManager<byte[]> bean
 * 2. Must provide MeterRegistry bean (usually via actuator)
 * 3. Must set rate-limiting.enabled=true to activate
 * 
 * Compatible with:
 * - Spring Boot 2.6.x, 2.7.x
 * - Java 11, 17, 21
 * - Both Lettuce and Jedis (via ProxyManager abstraction)
 */
@Configuration
@ConditionalOnClass(Bucket.class)
@ConditionalOnProperty(prefix = "rate-limiting", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitAutoConfiguration {
    
    private static final Logger log = LoggerFactory.getLogger(RateLimitAutoConfiguration.class);
    
    public RateLimitAutoConfiguration() {
        log.info("=== Rate Limit Starter Auto-Configuration Initializing ===");
        log.info("Version: 1.0.0 | Compatible: Spring Boot 2.6+, Java 11+");
    }
    
    /**
     * Configuration validator - runs at startup to catch misconfigurations early.
     */
    @Bean
    @ConditionalOnMissingBean
    public RateLimitConfigValidator rateLimitConfigValidator(RateLimitProperties properties) {
        log.info("Registering RateLimitConfigValidator");
        return new RateLimitConfigValidator(properties);
    }
    
    /**
     * Rule matcher - converts YAML config to RateLimitRule objects.
     */
    @Bean
    @ConditionalOnMissingBean
    public RateLimitRuleMatcher rateLimitRuleMatcher(RateLimitProperties properties) {
        log.info("Registering RateLimitRuleMatcher");
        return new RateLimitRuleMatcher(properties);
    }
    
    /**
     * Request context extractor.
     */
    @Bean
    @ConditionalOnMissingBean
    public RequestContextExtractor requestContextExtractor() {
        log.info("Registering RequestContextExtractor");
        return new RequestContextExtractor();
    }
    
    /**
     * API-based rate limit key strategy.
     */
    @Bean
    @ConditionalOnMissingBean
    public ApiKeyStrategy apiKeyStrategy() {
        return new ApiKeyStrategy();
    }
    
    /**
     * Client-based rate limit key strategy.
     */
    @Bean
    @ConditionalOnMissingBean
    public ClientIdKeyStrategy clientIdKeyStrategy() {
        return new ClientIdKeyStrategy();
    }
    
    /**
     * User-based rate limit key strategy.
     */
    @Bean
    @ConditionalOnMissingBean
    public UserIdKeyStrategy userIdKeyStrategy() {
        return new UserIdKeyStrategy();
    }
    
    /**
     * IP-based rate limit key strategy.
     */
    @Bean
    @ConditionalOnMissingBean
    public IpKeyStrategy ipKeyStrategy() {
        return new IpKeyStrategy();
    }
    
    /**
     * Default rate limit key strategy.
     */
    @Bean
    @ConditionalOnMissingBean
    public DefaultKeyStrategy defaultKeyStrategy() {
        return new DefaultKeyStrategy();
    }
    
    /**
     * Key resolver - orchestrates strategies.
     */
    @Bean
    @ConditionalOnMissingBean
    public RateLimitKeyResolver rateLimitKeyResolver(List<RateLimitKeyStrategy> strategies) {
        log.info("Registering RateLimitKeyResolver with {} strategies", strategies.size());
        return new RateLimitKeyResolver(strategies);
    }
    
    /**
     * Bucket configuration factory.
     */
    @Bean
    @ConditionalOnMissingBean
    public BucketConfigurationFactory bucketConfigurationFactory() {
        log.info("Registering BucketConfigurationFactory");
        return new BucketConfigurationFactory();
    }
    
    /**
     * Bucket manager - REQUIRES ProxyManager bean from host application.
     */
    @Bean
    @ConditionalOnBean(ProxyManager.class)
    @ConditionalOnMissingBean
    public BucketManager bucketManager(
            ProxyManager<byte[]> proxyManager,
            BucketConfigurationFactory configFactory,
            RateLimitProperties properties) {
        log.info("Registering BucketManager (distributed Redis-backed)");
        return new BucketManager(proxyManager, configFactory, properties);
    }
    
    /**
     * Two-level bucket manager - local + distributed.
     */
    @Bean
    @ConditionalOnBean(BucketManager.class)
    @ConditionalOnMissingBean
    public TwoLevelBucketManager twoLevelBucketManager(
            BucketManager bucketManager,
            BucketConfigurationFactory configFactory,
            RateLimitProperties properties) {
        log.info("Registering TwoLevelBucketManager (local + distributed)");
        return new TwoLevelBucketManager(bucketManager, configFactory, properties);
    }
    
    /**
     * Metrics publisher - REQUIRES MeterRegistry bean.
     */
    @Bean
    @ConditionalOnBean(MeterRegistry.class)
    @ConditionalOnMissingBean
    public RateLimitMetricsPublisher rateLimitMetricsPublisher(MeterRegistry meterRegistry) {
        log.info("Registering RateLimitMetricsPublisher");
        return new RateLimitMetricsPublisher(meterRegistry);
    }
    
    /**
     * Rate limit filter registration with configurable order.
     */
    @Bean
    @ConditionalOnBean({TwoLevelBucketManager.class, RateLimitMetricsPublisher.class})
    @ConditionalOnMissingBean
    public FilterRegistrationBean<RateLimitFilter> rateLimitFilterRegistration(
            RateLimitProperties properties,
            RequestContextExtractor contextExtractor,
            RateLimitRuleMatcher ruleMatcher,
            RateLimitKeyResolver keyResolver,
            TwoLevelBucketManager twoLevelBucketManager,
            RateLimitMetricsPublisher metricsPublisher,
            @Value("${rate-limiting.filter.order:1}") int filterOrder) {
        
        log.info("Registering RateLimitFilter with order={}", filterOrder);
        
        RateLimitFilter filter = new RateLimitFilter(
                properties,
                contextExtractor,
                ruleMatcher,
                keyResolver,
                twoLevelBucketManager,
                metricsPublisher
        );
        
        FilterRegistrationBean<RateLimitFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(filterOrder);
        registration.addUrlPatterns("/*");
        
        log.info("=== Rate Limit Starter Configured Successfully ===");
        
        return registration;
    }
}
