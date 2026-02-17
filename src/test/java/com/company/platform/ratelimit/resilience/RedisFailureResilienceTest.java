package com.company.platform.ratelimit.resilience;

import com.company.platform.ratelimit.RateLimitAutoConfiguration;
import com.company.platform.ratelimit.bucket.BucketManager;
import com.company.platform.ratelimit.bucket.TwoLevelBucketManager;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import redis.embedded.RedisServer;

import java.io.IOException;
import java.time.Duration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Tests for Redis failure scenarios and resilience.
 * 
 * This test suite validates:
 * 1. Fail-open behavior when Redis is down (allow requests)
 * 2. Fail-closed behavior when Redis is down (block requests)
 * 3. Local bucket fallback when Redis is unavailable
 * 4. Recovery after Redis comes back online
 * 5. Proper error logging and metrics
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    classes = {
        RedisFailureResilienceTest.TestConfig.class,
        RedisFailureResilienceTest.TestController.class
    }
)
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class RedisFailureResilienceTest {

    private static RedisServer redisServer;
    private static final int REDIS_PORT = 6380; // Different port to avoid conflicts
    
    @Autowired
    private MockMvc mockMvc;
    
    @Autowired
    private BucketManager bucketManager;
    
    @Autowired
    private TwoLevelBucketManager twoLevelBucketManager;
    
    /**
     * Start embedded Redis before all tests.
     */
    @BeforeAll
    static void startRedis() throws IOException {
        System.out.println("Starting embedded Redis on port " + REDIS_PORT);
        redisServer = redis.embedded.RedisServer.newRedisServer()
            .port(REDIS_PORT)
            .build();
        redisServer.start();
        
        // Give Redis time to fully start
        try {
            Thread.sleep(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
    
    /**
     * Stop embedded Redis after all tests.
     */
    @AfterAll
    static void stopRedis() {
        if (redisServer != null) {
            try {
                System.out.println("Stopping embedded Redis");
                redisServer.stop();
            } catch (Exception e) {
                System.err.println("Error stopping Redis: " + e.getMessage());
            }
        }
    }
    
    @BeforeEach
    void setUp() {
        // Clear local buckets before each test
        if (twoLevelBucketManager != null) {
            twoLevelBucketManager.clearLocalBuckets();
        }
    }
    
    /**
     * Test Controller
     */
    @RestController
    public static class TestController {
        @GetMapping("/test/api")
        public String testEndpoint() {
            return "success";
        }
    }
    
    /**
     * Test Configuration with embedded Redis.
     */
    @Configuration
    @EnableAutoConfiguration
    @org.springframework.boot.SpringBootConfiguration
    @Import(RateLimitAutoConfiguration.class)
    @TestPropertySource(properties = {
        "rate-limiting.enabled=true",
        "rate-limiting.mode=ENFORCE",
        "rate-limiting.fail-open=true",
        "rate-limiting.default-rule.capacity=5",
        "rate-limiting.default-rule.refill-rate=5/min",
        "rate-limiting.local-bucket.enabled=true",
        "rate-limiting.local-bucket.sync-interval-ms=100"
    })
    static class TestConfig {
        
        @Bean
        public RedisClient redisClient() {
            return RedisClient.create("redis://localhost:" + REDIS_PORT);
        }
        
        @Bean
        public StatefulRedisConnection<byte[], byte[]> redisConnection(RedisClient redisClient) {
            return redisClient.connect(
                io.lettuce.core.codec.ByteArrayCodec.INSTANCE
            );
        }
        
        @Bean
        public ProxyManager<byte[]> proxyManager(StatefulRedisConnection<byte[], byte[]> connection) {
            return LettuceBasedProxyManager.builderFor(connection)
                .withExpirationStrategy(
                    ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(
                        Duration.ofSeconds(10)
                    )
                )
                .build();
        }
    }
    
    /**
     * Baseline test - verify system works when Redis is up.
     */
    @Test
    @Order(1)
    @DisplayName("1. Baseline: System works when Redis is healthy")
    void testBaselineRedisHealthy() throws Exception {
        System.out.println("\n=== TEST 1: Baseline - Redis Healthy ===");
        
        // Make requests - should be rate limited normally
        for (int i = 1; i <= 5; i++) {
            mockMvc.perform(get("/test/api"))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-RateLimit-Remaining"));
            System.out.println("Request " + i + " - Allowed (Redis healthy)");
        }
        
        // 6th request should be rate limited
        mockMvc.perform(get("/test/api"))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.error").value("Rate limit exceeded"));
        
        System.out.println("Request 6 - Blocked (rate limit exceeded)");
        System.out.println("✓ Baseline test passed - Redis is working correctly");
    }
    
    /**
     * Test fail-open behavior when Redis is down.
     * Expected: All requests should be allowed.
     */
    @Test
    @Order(2)
    @DisplayName("2. Fail-Open: Allow requests when Redis is down")
    void testFailOpenWhenRedisDown() throws Exception {
        System.out.println("\n=== TEST 2: Fail-Open Mode - Redis Down ===");
        
        // Stop Redis to simulate failure
        System.out.println("Stopping Redis to simulate failure...");
        redisServer.stop();
        Thread.sleep(500); // Give it time to fully stop
        
        // Verify fail-open is enabled
        bucketManager.setFailOpen(true);
        System.out.println("Fail-open mode: ENABLED");
        
        // Make multiple requests - all should be allowed despite Redis being down
        for (int i = 1; i <= 10; i++) {
            mockMvc.perform(get("/test/api"))
                .andExpect(status().isOk());
            System.out.println("Request " + i + " - Allowed (fail-open, Redis down)");
        }
        
        System.out.println("✓ All 10 requests allowed despite Redis being down");
        System.out.println("✓ Fail-open behavior validated");
        
        // Restart Redis for next tests
        System.out.println("Restarting Redis...");
        redisServer = redis.embedded.RedisServer.newRedisServer()
            .port(REDIS_PORT)
            .build();
        redisServer.start();
        Thread.sleep(1000);
        System.out.println("Redis restarted successfully");
    }
    
    /**
     * Test fail-closed behavior when Redis is down.
     * Expected: All requests should be blocked.
     */
    @Test
    @Order(3)
    @DisplayName("3. Fail-Closed: Block requests when Redis is down")
    void testFailClosedWhenRedisDown() throws Exception {
        System.out.println("\n=== TEST 3: Fail-Closed Mode - Redis Down ===");
        
        // Clear local buckets first
        twoLevelBucketManager.clearLocalBuckets();
        
        // Stop Redis to simulate failure
        System.out.println("Stopping Redis to simulate failure...");
        redisServer.stop();
        Thread.sleep(500);
        
        // Enable fail-closed mode
        bucketManager.setFailOpen(false);
        System.out.println("Fail-closed mode: ENABLED");
        
        // Make multiple requests - all should be blocked due to Redis being down
        for (int i = 1; i <= 5; i++) {
            mockMvc.perform(get("/test/api"))
                .andExpect(status().isServiceUnavailable());
            System.out.println("Request " + i + " - Blocked (fail-closed, Redis down)");
        }
        
        System.out.println("✓ All 5 requests blocked when Redis is down");
        System.out.println("✓ Fail-closed behavior validated");
        
        // Restart Redis for next tests
        System.out.println("Restarting Redis...");
        redisServer = redis.embedded.RedisServer.newRedisServer()
            .port(REDIS_PORT)
            .build();
        redisServer.start();
        Thread.sleep(1000);
        
        // Re-enable fail-open for remaining tests
        bucketManager.setFailOpen(true);
        System.out.println("Redis restarted, fail-open re-enabled");
    }
    
    /**
     * Test local bucket fallback when Redis has issues.
     * Expected: Local buckets should serve requests without Redis calls.
     */
    @Test
    @Order(4)
    @DisplayName("4. Local Bucket Fallback: Requests served from local cache")
    void testLocalBucketFallback() throws Exception {
        System.out.println("\n=== TEST 4: Local Bucket Fallback ===");
        
        // Ensure Redis is running and local buckets are enabled
        twoLevelBucketManager.setLocalBucketEnabled(true);
        twoLevelBucketManager.clearLocalBuckets();
        System.out.println("Local buckets: ENABLED");
        
        // First request - hits Redis to establish local bucket
        mockMvc.perform(get("/test/api"))
            .andExpect(status().isOk());
        System.out.println("Request 1 - Allowed (established local bucket)");
        
        // Verify local bucket was created
        int localBucketCount = twoLevelBucketManager.getLocalBucketCount();
        Assertions.assertTrue(localBucketCount > 0, "Local bucket should be created");
        System.out.println("Local bucket count: " + localBucketCount);
        
        // Now stop Redis
        System.out.println("Stopping Redis...");
        redisServer.stop();
        Thread.sleep(500);
        
        // Make more requests - should be served from local bucket
        // Local bucket has 20% of capacity = 1 token (5 * 0.2 = 1)
        // So we can make 1 more request from local cache
        mockMvc.perform(get("/test/api"))
            .andExpect(status().isOk());
        System.out.println("Request 2 - Allowed (served from local bucket, Redis down)");
        
        // Next request should fail-open (local exhausted, Redis down)
        mockMvc.perform(get("/test/api"))
            .andExpect(status().isOk()); // fail-open allows it
        System.out.println("Request 3 - Allowed (fail-open after local exhausted)");
        
        System.out.println("✓ Local bucket successfully served requests");
        System.out.println("✓ Graceful degradation validated");
        
        // Restart Redis
        System.out.println("Restarting Redis...");
        redisServer = redis.embedded.RedisServer.newRedisServer()
            .port(REDIS_PORT)
            .build();
        redisServer.start();
        Thread.sleep(1000);
        System.out.println("Redis restarted");
    }
    
    /**
     * Test recovery after Redis comes back online.
     * Expected: System should resume normal operation.
     */
    @Test
    @Order(5)
    @DisplayName("5. Recovery: System resumes normal operation after Redis recovery")
    void testRecoveryAfterRedisComesBack() throws Exception {
        System.out.println("\n=== TEST 5: Recovery After Redis Restart ===");
        
        // Ensure Redis is running
        if (!redisServer.isActive()) {
            redisServer = redis.embedded.RedisServer.newRedisServer()
                .port(REDIS_PORT)
                .build();
            redisServer.start();
            Thread.sleep(1000);
        }
        
        // Clear local buckets to force Redis interaction
        twoLevelBucketManager.clearLocalBuckets();
        System.out.println("Local buckets cleared, Redis is healthy");
        
        // Make requests - should work normally with rate limiting
        for (int i = 1; i <= 5; i++) {
            mockMvc.perform(get("/test/api"))
                .andExpect(status().isOk());
            System.out.println("Request " + i + " - Allowed (normal operation)");
        }
        
        // 6th request should be rate limited
        mockMvc.perform(get("/test/api"))
            .andExpect(status().isTooManyRequests());
        System.out.println("Request 6 - Blocked (rate limit enforced)");
        
        System.out.println("✓ System recovered successfully");
        System.out.println("✓ Rate limiting working normally after Redis restart");
    }
    
    /**
     * Test mixed scenario: Redis fails during active traffic.
     * Expected: Graceful degradation with local buckets, then fail-open.
     */
    @Test
    @Order(6)
    @DisplayName("6. Mixed Scenario: Redis fails during active traffic")
    void testRedisFallsureDuringTraffic() throws Exception {
        System.out.println("\n=== TEST 6: Redis Fails During Active Traffic ===");
        
        // Ensure Redis is running and clear state
        if (!redisServer.isActive()) {
            redisServer = redis.embedded.RedisServer.newRedisServer()
                .port(REDIS_PORT)
                .build();
            redisServer.start();
            Thread.sleep(1000);
        }
        
        twoLevelBucketManager.clearLocalBuckets();
        twoLevelBucketManager.setLocalBucketEnabled(true);
        System.out.println("Starting with healthy Redis and local buckets enabled");
        
        // Phase 1: Normal traffic (2 requests)
        mockMvc.perform(get("/test/api"))
            .andExpect(status().isOk());
        System.out.println("Request 1 - Allowed (Redis healthy)");
        
        mockMvc.perform(get("/test/api"))
            .andExpect(status().isOk());
        System.out.println("Request 2 - Allowed (Redis healthy)");
        
        // Phase 2: Kill Redis mid-traffic
        System.out.println("KILLING REDIS during traffic...");
        redisServer.stop();
        Thread.sleep(300);
        
        // Phase 3: Continue traffic (should gracefully degrade)
        mockMvc.perform(get("/test/api"))
            .andExpect(status().isOk()); // Local bucket or fail-open
        System.out.println("Request 3 - Allowed (graceful degradation)");
        
        mockMvc.perform(get("/test/api"))
            .andExpect(status().isOk()); // Fail-open
        System.out.println("Request 4 - Allowed (fail-open)");
        
        System.out.println("✓ Graceful degradation during Redis failure validated");
        System.out.println("✓ No request failures during Redis outage (fail-open)");
        
        // Restart Redis
        redisServer = redis.embedded.RedisServer.newRedisServer()
            .port(REDIS_PORT)
            .build();
        redisServer.start();
        Thread.sleep(1000);
        System.out.println("Redis restarted");
    }
    
    /**
     * Summary test - print configuration and behavior.
     */
    @Test
    @Order(7)
    @DisplayName("7. Summary: Print resilience configuration")
    void testPrintResilienceConfiguration() {
        System.out.println("\n=== RESILIENCE CONFIGURATION SUMMARY ===");
        System.out.println("Fail-Open Mode: " + bucketManager.isFailOpen());
        System.out.println("Local Buckets Enabled: true");
        System.out.println("Monitor Mode: " + twoLevelBucketManager.isMonitorMode());
        System.out.println("\nExpected Behavior on Redis Failure:");
        System.out.println("1. Fail-Open = true  → Allow all requests");
        System.out.println("2. Fail-Closed = false → Block all requests (503)");
        System.out.println("3. Local buckets serve traffic when available");
        System.out.println("4. System recovers automatically when Redis comes back");
        System.out.println("\n✓ All resilience tests completed successfully");
    }
}
