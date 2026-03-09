package com.company.platform.ratelimit;

import com.company.platform.ratelimit.bucket.BucketConfigurationFactory;
import com.company.platform.ratelimit.bucket.BucketManager;
import com.company.platform.ratelimit.bucket.TwoLevelBucketManager;
import com.company.platform.ratelimit.config.RateLimitConfigValidator;
import com.company.platform.ratelimit.config.RateLimitProperties;
import com.company.platform.ratelimit.filter.RateLimitFilter;
import com.company.platform.ratelimit.key.*;
import com.company.platform.ratelimit.newrelic.NewRelicRateLimitHelper;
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
import org.springframework.core.Ordered;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.servlet.DispatcherType;
import java.util.EnumSet;
import java.util.List;

/**
 * Production-ready auto-configuration for rate limiting.
 * <p>
 * Design principles:
 * <ul>
 *   <li>NO component scanning – all beans declared via @Bean only</li>
 *   <li>Opt-in activation – rate-limiting.enabled=true AND ProxyManager required</li>
 *   <li>If ProxyManager is missing – starter does not activate, no startup failure</li>
 *   <li>Does NOT create RedisConnectionFactory or ProxyManager – host must provide ProxyManager&lt;byte[]&gt;</li>
 *   <li>Bucket4j 8.10.x (Spring-Data-Redis support was removed in 8.2; use Lettuce/Jedis/Redisson)</li>
 *   <li>Spring Boot 2.6.x, Java 11, javax.* only</li>
 * </ul>
 * <p>
 * Activation requires BOTH:
 * <ol>
 *   <li>rate-limiting.enabled=true</li>
 *   <li>ProxyManager&lt;byte[]&gt; bean (from host, e.g. LettuceBasedProxyManager or JedisBasedProxyManager)</li>
 * </ol>
 * Host may optionally provide MeterRegistry for metrics (e.g. via actuator).
 */
@Configuration
@ConditionalOnClass(Bucket.class)
@ConditionalOnProperty(prefix = "rate-limiting", name = "enabled", havingValue = "true", matchIfMissing = false)
@EnableConfigurationProperties(RateLimitProperties.class)
@AutoConfigureAfter(RedisProxyManagerAutoConfiguration.class)
public class RateLimitAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(RateLimitAutoConfiguration.class);

    public RateLimitAutoConfiguration() {
        log.info("Rate Limit Starter Auto-Configuration loading (rate-limiting.enabled=true; requires ProxyManager from host for full activation)");
    }

    // -------------------------------------------------------------------------
    // Validator – runs only when rate-limiting.enabled=true
    // -------------------------------------------------------------------------

    @Bean
    @ConditionalOnProperty(prefix = "rate-limiting", name = "enabled", havingValue = "true")
    @ConditionalOnMissingBean
    public RateLimitConfigValidator rateLimitConfigValidator(RateLimitProperties properties) {
        log.info("Registering RateLimitConfigValidator");
        return new RateLimitConfigValidator(properties);
    }

    // -------------------------------------------------------------------------
    // Rule matcher and context extractor
    // -------------------------------------------------------------------------

    @Bean
    @ConditionalOnMissingBean
    public RateLimitRuleMatcher rateLimitRuleMatcher(RateLimitProperties properties) {
        log.info("Registering RateLimitRuleMatcher");
        RateLimitRuleMatcher matcher = new RateLimitRuleMatcher(properties);
        matcher.initialize();
        return matcher;
    }

    @Bean
    @ConditionalOnMissingBean
    public RequestContextExtractor requestContextExtractor() {
        log.info("Registering RequestContextExtractor");
        return new RequestContextExtractor();
    }

    // -------------------------------------------------------------------------
    // Key strategies (no @Component – all declared here)
    // -------------------------------------------------------------------------

    @Bean
    @ConditionalOnMissingBean
    public ApiKeyStrategy apiKeyStrategy() {
        return new ApiKeyStrategy();
    }

    @Bean
    @ConditionalOnMissingBean
    public ClientIdKeyStrategy clientIdKeyStrategy() {
        return new ClientIdKeyStrategy();
    }

    @Bean
    @ConditionalOnMissingBean
    public UserIdKeyStrategy userIdKeyStrategy() {
        return new UserIdKeyStrategy();
    }

    @Bean
    @ConditionalOnMissingBean
    public IpKeyStrategy ipKeyStrategy() {
        return new IpKeyStrategy();
    }

    @Bean
    @ConditionalOnMissingBean
    public DefaultKeyStrategy defaultKeyStrategy() {
        return new DefaultKeyStrategy();
    }

    @Bean
    @ConditionalOnMissingBean
    public RateLimitKeyResolver rateLimitKeyResolver(
            List<RateLimitKeyStrategy> strategies,
            @Value("${spring.application.name:default-service}") String serviceName) {
        log.info("Registering RateLimitKeyResolver with {} strategies", strategies.size());
        return new RateLimitKeyResolver(strategies, serviceName);
    }

    // -------------------------------------------------------------------------
    // Bucket factory and managers – require ProxyManager from host
    // -------------------------------------------------------------------------

    @Bean
    @ConditionalOnMissingBean
    public BucketConfigurationFactory bucketConfigurationFactory(
            @Value("${rate-limiting.bucket.minimum-ttl-seconds:60}") long minimumTtlSeconds) {
        log.info("Registering BucketConfigurationFactory (minimumTtlSeconds={})", minimumTtlSeconds);
        return new BucketConfigurationFactory(minimumTtlSeconds);
    }

    @Bean
    @ConditionalOnBean(ProxyManager.class)
    @ConditionalOnMissingBean
    public BucketManager bucketManager(
            ProxyManager<byte[]> proxyManager,
            BucketConfigurationFactory configFactory,
            RateLimitProperties properties,
            @Value("${rate-limiting.fail-open:true}") boolean failOpen) {
        log.info("Registering BucketManager (distributed, ProxyManager provided by host)");
        return new BucketManager(proxyManager, configFactory, properties, failOpen);
    }

    @Bean
    @ConditionalOnBean(BucketManager.class)
    @ConditionalOnMissingBean
    public TwoLevelBucketManager twoLevelBucketManager(
            BucketManager bucketManager,
            BucketConfigurationFactory configFactory,
            RateLimitProperties properties,
            @Value("${rate-limiting.local-bucket.enabled:true}") boolean localBucketEnabled,
            @Value("${rate-limiting.local-bucket.sync-interval-ms:1000}") long syncIntervalMs) {
        log.info("Registering TwoLevelBucketManager (localBucketEnabled={}, syncIntervalMs={})", localBucketEnabled, syncIntervalMs);
        return new TwoLevelBucketManager(bucketManager, configFactory, properties, localBucketEnabled, syncIntervalMs);
    }

    // -------------------------------------------------------------------------
    // Metrics – always created; when MeterRegistry is missing, publisher is no-op so filter still works
    // -------------------------------------------------------------------------

    @Bean
    @ConditionalOnMissingBean
    public RateLimitMetricsPublisher rateLimitMetricsPublisher(
            @org.springframework.beans.factory.annotation.Autowired(required = false) MeterRegistry meterRegistry) {
        log.info("Registering RateLimitMetricsPublisher");
        return new RateLimitMetricsPublisher(meterRegistry);
    }

    @Bean
    @ConditionalOnMissingBean
    public NewRelicRateLimitHelper newRelicRateLimitHelper() {
        log.info("Registering NewRelicRateLimitHelper for New Relic observability");
        return new NewRelicRateLimitHelper();
    }

    // -------------------------------------------------------------------------
    // Filter – only when ProxyManager chain and metrics are available
    // -------------------------------------------------------------------------

    @Bean
    @ConditionalOnBean({TwoLevelBucketManager.class, RateLimitMetricsPublisher.class})
    @ConditionalOnMissingBean(name = "rateLimitFilterRegistration")
    @ConditionalOnProperty(prefix = "rate-limiting", name = "use-interceptor", havingValue = "false")
    public FilterRegistrationBean<RateLimitFilter> rateLimitFilterRegistration(
            RateLimitProperties properties,
            RequestContextExtractor contextExtractor,
            RateLimitRuleMatcher ruleMatcher,
            RateLimitKeyResolver keyResolver,
            TwoLevelBucketManager twoLevelBucketManager,
            RateLimitMetricsPublisher metricsPublisher,
            @org.springframework.beans.factory.annotation.Autowired(required = false) NewRelicRateLimitHelper newRelicHelper) {

        int order = properties.getFilterOrder();
        log.info("Registering RateLimitFilter with order={} (runs after Spring Security when order >= 0 so JWT client_id is available for client rules)", order);

        RateLimitFilter filter = new RateLimitFilter(
                properties,
                contextExtractor,
                ruleMatcher,
                keyResolver,
                twoLevelBucketManager,
                metricsPublisher,
                newRelicHelper
        );

        FilterRegistrationBean<RateLimitFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(order);
        registration.addUrlPatterns("/*");
        registration.setDispatcherTypes(EnumSet.of(DispatcherType.REQUEST, DispatcherType.ASYNC, DispatcherType.FORWARD));

        log.info("Rate Limit Starter configured successfully (filter registered)");

        return registration;
    }
}
