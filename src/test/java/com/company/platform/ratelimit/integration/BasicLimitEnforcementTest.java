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

/**
 * Test 1: Basic Limit Enforcement
 * 
 * Config:
 * - capacity: 5
 * - refillRate: 5/min
 * 
 * Expected:
 * - 5 requests → 200 OK
 * - 6th request → 429 Too Many Requests
 * - Controller NOT called on 429
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    classes = {
        BasicLimitEnforcementTest.TestConfig.class,
        BasicLimitEnforcementTest.TestController.class
    }
)
@AutoConfigureMockMvc
@ActiveProfiles("test-basic")
@DisplayName("Test 1: Basic Limit Enforcement")
public class BasicLimitEnforcementTest {

    private static RedisServer redisServer;
    private static final int REDIS_PORT = 6371;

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
    @DisplayName("Should allow 5 requests then block 6th request")
    public void testBasicLimitEnforcement() throws Exception {
        // Given: Rate limit of 5 requests per minute
        int expectedAllowed = 5;

        // When: Send 5 requests
        for (int i = 1; i <= expectedAllowed; i++) {
            mockMvc.perform(get("/api/test")
                    .header("X-Forwarded-For", "192.168.1.100"))
                .andExpect(status().isOk())
                .andExpect(content().string("success"));
        }

        // Then: Controller should have been called 5 times
        assertEquals(expectedAllowed, testController.getCallCount(),
            "Controller should be called exactly 5 times");

        // When: Send 6th request
        mockMvc.perform(get("/api/test")
                .header("X-Forwarded-For", "192.168.1.100"))
            .andExpect(status().isTooManyRequests());

        // Then: Controller should still be 5 (NOT called on 429)
        assertEquals(expectedAllowed, testController.getCallCount(),
            "Controller should NOT be called when rate limit exceeded");

        // Verify metrics
        Counter blockedCounter = meterRegistry.find("rate_limit.blocked").counter();
        assertNotNull(blockedCounter, "Blocked metric should exist");
        assertTrue(blockedCounter.count() >= 1, "At least 1 request should be blocked");
    }

    @RestController
    public static class TestController {
        private final AtomicInteger callCount = new AtomicInteger(0);

        @GetMapping("/api/test")
        public String testEndpoint() {
            callCount.incrementAndGet();
            return "success";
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
