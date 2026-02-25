package com.company.platform.ratelimit;

import com.company.platform.ratelimit.config.RateLimitProperties;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Auto-configures Redis-backed ProxyManager for rate limiting when the host does not provide one.
 * <p>
 * Enables true "add dependency + config only" usage: no custom Java config needed in the service.
 * <p>
 * Redis connection is taken from (in order):
 * <ul>
 *   <li>{@code rate-limiting.redis.host} / {@code rate-limiting.redis.port}</li>
 *   <li>{@code spring.redis.host} / {@code spring.redis.port}</li>
 *   <li>default: localhost:6379</li>
 * </ul>
 * Services that use a different key (e.g. {@code redis.host}) can set
 * {@code rate-limiting.redis.host: ${redis.host}} in their YAML.
 */
@Configuration
@ConditionalOnProperty(prefix = "rate-limiting", name = "enabled", havingValue = "true")
@ConditionalOnMissingBean(ProxyManager.class)
@ConditionalOnClass(RedisClient.class)
public class RedisProxyManagerAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(RedisProxyManagerAutoConfiguration.class);

    @org.springframework.beans.factory.annotation.Value("${rate-limiting.redis.host:${spring.redis.host:localhost}}")
    private String redisHost;

    @org.springframework.beans.factory.annotation.Value("${rate-limiting.redis.port:${spring.redis.port:6379}}")
    private int redisPort;

    @org.springframework.beans.factory.annotation.Value("${rate-limiting.bucket.minimum-ttl-seconds:60}")
    private int minimumTtlSeconds;

    @Autowired(required = false)
    private RateLimitProperties rateLimitProperties;

    @Bean(name = "rateLimitRedisClient", destroyMethod = "shutdown")
    public RedisClient rateLimitRedisClient() {
        String redisUri = String.format("redis://%s:%d", redisHost, redisPort);
        log.info("Rate limit: Creating Redis client for: {}", redisUri);
        return RedisClient.create(redisUri);
    }

    @Bean(name = "rateLimitRedisConnection", destroyMethod = "close")
    public StatefulRedisConnection<byte[], byte[]> rateLimitRedisConnection(RedisClient rateLimitRedisClient) {
        RedisCodec<byte[], byte[]> codec = RedisCodec.of(ByteArrayCodec.INSTANCE, ByteArrayCodec.INSTANCE);
        return rateLimitRedisClient.connect(codec);
    }

    @Bean
    public ProxyManager<byte[]> proxyManager(StatefulRedisConnection<byte[], byte[]> rateLimitRedisConnection) {
        log.info("Rate limit: Creating ProxyManager with Lettuce backend (starter-provided)");
        Duration ttl = calculateOptimalTtl();
        log.info("Rate limit: ProxyManager TTL set to: {} seconds", ttl.getSeconds());
        ExpirationAfterWriteStrategy expirationStrategy =
                ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(ttl);
        return LettuceBasedProxyManager
                .builderFor(rateLimitRedisConnection)
                .withExpirationStrategy(expirationStrategy)
                .build();
    }

    private Duration calculateOptimalTtl() {
        Duration maxRefillDuration = findMaxRefillDuration();
        Duration calculatedTtl = maxRefillDuration.multipliedBy(2);
        Duration minimumTtl = Duration.ofSeconds(minimumTtlSeconds);
        return calculatedTtl.compareTo(minimumTtl) > 0 ? calculatedTtl : minimumTtl;
    }

    private Duration findMaxRefillDuration() {
        if (rateLimitProperties == null) {
            return Duration.ofMinutes(1);
        }
        Duration max = Duration.ofMinutes(1);
        try {
            if (rateLimitProperties.getDefaultRule() != null) {
                max = maxDuration(max, rateLimitProperties.getDefaultRule().getRefillRate());
            }
            if (rateLimitProperties.getApis() != null) {
                for (com.company.platform.ratelimit.config.ApiRuleConfig rule : rateLimitProperties.getApis().values()) {
                    max = maxDuration(max, rule.getRefillRate());
                }
            }
            if (rateLimitProperties.getClients() != null) {
                for (com.company.platform.ratelimit.config.GroupRuleConfig rule : rateLimitProperties.getClients().values()) {
                    max = maxDuration(max, rule.getRefillRate());
                }
            }
        } catch (Exception e) {
            log.debug("Rate limit TTL fallback to 1 min: {}", e.getMessage());
        }
        return max;
    }

    private Duration maxDuration(Duration currentMax, String refillRate) {
        Duration d = parseRefillRateToDuration(refillRate);
        return d.compareTo(currentMax) > 0 ? d : currentMax;
    }

    private Duration parseRefillRateToDuration(String refillRate) {
        if (refillRate == null || refillRate.trim().isEmpty()) {
            return Duration.ofMinutes(1);
        }
        String unit = refillRate.trim().toLowerCase().split("/").length >= 2
                ? refillRate.trim().toLowerCase().split("/")[1].trim()
                : "min";
        switch (unit) {
            case "sec":
            case "second":
            case "seconds":
                return Duration.ofSeconds(1);
            case "min":
            case "minute":
            case "minutes":
                return Duration.ofMinutes(1);
            case "hour":
            case "hours":
                return Duration.ofHours(1);
            case "day":
            case "days":
                return Duration.ofDays(1);
            default:
                return Duration.ofMinutes(1);
        }
    }
}
