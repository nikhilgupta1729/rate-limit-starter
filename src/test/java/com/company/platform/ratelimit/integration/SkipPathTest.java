package com.company.platform.ratelimit.integration;

import com.company.platform.ratelimit.RateLimitAutoConfiguration;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.async.RedisAsyncCommands;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import redis.embedded.RedisServer;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    classes = {
        SkipPathTest.TestConfig.class,
        SkipPathTest.TestController.class
    }
)
@AutoConfigureMockMvc
@ActiveProfiles("test-skip")
@DisplayName("Test 3: Skip Path")
public class SkipPathTest {

    private static RedisServer redisServer;
    private static final int REDIS_PORT = 6373;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private TestController testController;
    
    @Autowired
    private StatefulRedisConnection<byte[], byte[]> redisConnection;

    @BeforeAll
    public static void startRedis() throws Exception {
        redisServer = redis.embedded.RedisServer.newRedisServer().port(REDIS_PORT).build();
        redisServer.start();
        System.out.println("✅ Embedded Redis started on port " + REDIS_PORT);
    }

    @AfterAll
    public static void stopRedis() {
        try {
            if (redisServer != null) {
                redisServer.stop();
                System.out.println("✅ Embedded Redis stopped");
            }
        } catch (Exception e) {
            System.err.println("Error stopping Redis: " + e.getMessage());
        }
    }

    @BeforeEach
    public void resetCounters() {
        testController.resetCallCount();
        meterRegistry.clear();
        try {
            redisConnection.sync().flushall();
        } catch (Exception e) {
            System.err.println("Warning: Could not flush Redis: " + e.getMessage());
        }
    }

    @Test
    @DisplayName("Should never rate limit /health endpoint")
    public void testSkipPath() throws Exception {
        // Given: Rate limit of 2 requests per minute
        // And: /health is in skip paths
        String clientIp = "192.168.1.102";
        int requestCount = 20;

        // When: Send 20 requests to /health (way more than the limit)
        for (int i = 1; i <= requestCount; i++) {
            mockMvc.perform(get("/health")
                    .header("X-Forwarded-For", clientIp))
                .andExpect(status().isOk())
                .andExpect(content().string("healthy"));
        }

        // Then: All requests should succeed
        assertEquals(requestCount, testController.getCallCount(),
            "All /health requests should succeed without rate limiting");

        // Verify no blocked metrics for health endpoint
        Counter blockedCounter = meterRegistry.find("rate_limit.blocked").counter();
        if (blockedCounter != null) {
            assertEquals(0, blockedCounter.count(),
                "No requests should be blocked for skip paths");
        }
    }

    @Test
    @DisplayName("Should still rate limit other endpoints")
    public void testSkipPathDoesNotAffectOtherEndpoints() throws Exception {
        // Given: /health is skipped but /api/test is not
        String clientIp = "192.168.1.103";

        // When: Send 10 requests to /health
        testController.resetCallCount();
        for (int i = 1; i <= 10; i++) {
            mockMvc.perform(get("/health")
                    .header("X-Forwarded-For", clientIp))
                .andExpect(status().isOk());
        }

        int healthCalls = testController.getCallCount();
        assertEquals(10, healthCalls, "All /health calls should succeed");

        // Then: /api/test should still be rate limited
        testController.resetCallCount();
        
        // First 2 should succeed
        mockMvc.perform(get("/api/test")
                .header("X-Forwarded-For", clientIp))
            .andExpect(status().isOk());
        
        mockMvc.perform(get("/api/test")
                .header("X-Forwarded-For", clientIp))
            .andExpect(status().isOk());

        // Third should be blocked
        mockMvc.perform(get("/api/test")
                .header("X-Forwarded-For", clientIp))
            .andExpect(status().isTooManyRequests());

        assertEquals(2, testController.getCallCount(),
            "/api/test should be rate limited normally");
    }

    @RestController
    public static class TestController {
        private final AtomicInteger callCount = new AtomicInteger(0);

        @GetMapping("/api/test")
        public String testEndpoint() {
            callCount.incrementAndGet();
            return "success";
        }

        @GetMapping("/health")
        public String health() {
            callCount.incrementAndGet();
            return "healthy";
        }

        public int getCallCount() {
            return callCount.get();
        }

        public void resetCallCount() {
            callCount.set(0);
        }
    }

    @Configuration
    @EnableAutoConfiguration
    @Import(RateLimitAutoConfiguration.class)
    public static class TestConfig {

        @Bean(destroyMethod = "shutdown")
        public RedisClient redisClient() {
            String redisUri = String.format("redis://localhost:%d", REDIS_PORT);
            return RedisClient.create(redisUri);
        }
        
        @Bean(destroyMethod = "close")
        public StatefulRedisConnection<byte[], byte[]> redisConnection(RedisClient redisClient) {
            RedisCodec<byte[], byte[]> codec = RedisCodec.of(ByteArrayCodec.INSTANCE, ByteArrayCodec.INSTANCE);
            return redisClient.connect(codec);
        }
        
        @Bean
        public ProxyManager<byte[]> proxyManager(StatefulRedisConnection<byte[], byte[]> connection) {
            RedisAsyncCommands<byte[], byte[]> asyncCommands = connection.async();
            ExpirationAfterWriteStrategy expirationStrategy = 
                ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(Duration.ofHours(1));
            
            return LettuceBasedProxyManager
                .builderFor(asyncCommands)
                .withExpirationStrategy(expirationStrategy)
                .build();
        }
    }
}
