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
        RefillTest.TestConfig.class,
        RefillTest.TestController.class
    }
)
@AutoConfigureMockMvc
@ActiveProfiles("test-refill")
@DisplayName("Test 2: Refill Works")
public class RefillTest {

    private static RedisServer redisServer;
    private static final int REDIS_PORT = 6372;

    @Autowired
    private MockMvc mockMvc;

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
        try {
            redisConnection.sync().flushall();
        } catch (Exception e) {
            System.err.println("Warning: Could not flush Redis: " + e.getMessage());
        }
    }

    @Test
    @DisplayName("Should allow requests again after refill duration")
    public void testRefillWorks() throws Exception {
        // Given: Rate limit of 3 requests per 3 seconds
        String clientIp = "192.168.1.101";

        // When: Exhaust the bucket (3 requests)
        for (int i = 1; i <= 3; i++) {
            mockMvc.perform(get("/api/test")
                    .header("X-Forwarded-For", clientIp))
                .andExpect(status().isOk());
        }

        // Then: 4th request should be blocked
        mockMvc.perform(get("/api/test")
                .header("X-Forwarded-For", clientIp))
            .andExpect(status().isTooManyRequests());

        int callCountBeforeRefill = testController.getCallCount();
        assertEquals(3, callCountBeforeRefill, "Should have exactly 3 successful calls");

        // When: Wait for refill (3 seconds + buffer)
        Thread.sleep(3500);

        // Then: Request should succeed after refill
        mockMvc.perform(get("/api/test")
                .header("X-Forwarded-For", clientIp))
            .andExpect(status().isOk())
            .andExpect(content().string("success"));

        // Verify controller was called again
        assertEquals(callCountBeforeRefill + 1, testController.getCallCount(),
            "Controller should be called again after refill");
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
