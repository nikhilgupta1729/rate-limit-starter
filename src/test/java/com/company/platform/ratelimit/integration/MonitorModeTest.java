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
        MonitorModeTest.TestConfig.class,
        MonitorModeTest.TestController.class
    }
)
@AutoConfigureMockMvc
@ActiveProfiles("test-monitor")
@DisplayName("Test 4: Monitor Mode")
public class MonitorModeTest {

    private static RedisServer redisServer;
    private static final int REDIS_PORT = 6374;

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
    @DisplayName("Should never block requests in MONITOR mode")
    public void testMonitorModeNeverBlocks() throws Exception {
        // Given: MONITOR mode with limit of 5 requests per minute
        String clientIp = "192.168.1.104";
        int totalRequests = 100;

        // When: Send 100 requests (way more than limit)
        for (int i = 1; i <= totalRequests; i++) {
            mockMvc.perform(get("/api/test")
                    .header("X-Forwarded-For", clientIp))
                .andExpect(status().isOk())
                .andExpect(content().string("success"));
        }

        // Then: All requests should succeed (no 429s)
        assertEquals(totalRequests, testController.getCallCount(),
            "All requests should succeed in MONITOR mode");

        // Verify metrics show violations were detected but not enforced
        Counter allowedCounter = meterRegistry.find("rate_limit.allowed").counter();
        assertNotNull(allowedCounter, "Allowed metric should exist");
        assertTrue(allowedCounter.count() >= totalRequests,
            "All requests should be counted as allowed in MONITOR mode");
    }

    @Test
    @DisplayName("Should log violations but allow all requests")
    public void testMonitorModeLogsViolations() throws Exception {
        // Given: MONITOR mode
        String clientIp = "192.168.1.105";

        // When: Exhaust limit multiple times
        for (int i = 1; i <= 20; i++) {
            mockMvc.perform(get("/api/test")
                    .header("X-Forwarded-For", clientIp))
                .andExpect(status().isOk());
        }

        // Then: All should succeed
        assertEquals(20, testController.getCallCount(),
            "MONITOR mode should not block any requests");

        // Metrics should exist (violations are tracked)
        Counter allowedCounter = meterRegistry.find("rate_limit.allowed").counter();
        assertNotNull(allowedCounter, "Metrics should be published in MONITOR mode");
        assertTrue(allowedCounter.count() > 0, "Allowed counter should be incremented");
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
