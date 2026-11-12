package com.ledgerline.ratelimit.service;

import com.ledgerline.ratelimit.config.RateLimitProperties;
import com.ledgerline.ratelimit.dto.RateLimitResult;
import com.ledgerline.ratelimit.enums.RateLimitFailurePolicy;
import com.ledgerline.ratelimit.enums.RateLimitTier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RateLimiterServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    private RateLimitProperties properties;
    private RateLimiterService rateLimiterService;

    @BeforeEach
    void setUp() {
        properties = new RateLimitProperties();
        properties.setEnabled(true);
        properties.setFailurePolicy(RateLimitFailurePolicy.FAIL_OPEN);
        properties.getAuth().setLimit(10);
        properties.getAuth().setWindowSeconds(60);
        properties.getFinancial().setLimit(30);
        properties.getFinancial().setWindowSeconds(60);
        properties.getDefaultTier().setLimit(120);
        properties.getDefaultTier().setWindowSeconds(60);

        rateLimiterService = new RateLimiterService(redisTemplate, properties);
    }

    @Test
    @DisplayName("Allowed request: within limit returns allowed=true with decremented remaining count")
    void tryAcquire_whenWithinLimit_returnsAllowed() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any()))
                .thenReturn(List.of(1L, 9L, 60L));

        RateLimitResult result = rateLimiterService.tryAcquire("rl:user:123:auth", RateLimitTier.AUTH);

        assertTrue(result.isAllowed());
        assertEquals(10L, result.getLimit());
        assertEquals(9L, result.getRemaining());
        assertEquals(60L, result.getResetSeconds());
        assertFalse(result.isDegraded());
    }

    @Test
    @DisplayName("Exceeded limit: returns allowed=false with remaining=0 and retryAfter seconds")
    void tryAcquire_whenLimitExceeded_returnsDeniedWithRetryAfter() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any()))
                .thenReturn(List.of(0L, 0L, 42L));

        RateLimitResult result = rateLimiterService.tryAcquire("rl:user:123:auth", RateLimitTier.AUTH);

        assertFalse(result.isAllowed());
        assertEquals(10L, result.getLimit());
        assertEquals(0L, result.getRemaining());
        assertEquals(42L, result.getResetSeconds());
        assertNotNull(result.getErrorMessage());
    }

    @Test
    @DisplayName("Separate clients: generates distinct isolation keys for different users and IPs")
    void tryAcquire_separateClients_usesDistinctKeys() {
        UUID user1 = UUID.randomUUID();
        UUID user2 = UUID.randomUUID();

        String keyUser1 = rateLimiterService.buildUserClientKey(user1, RateLimitTier.FINANCIAL);
        String keyUser2 = rateLimiterService.buildUserClientKey(user2, RateLimitTier.FINANCIAL);
        String keyIp1 = rateLimiterService.buildIpClientKey("192.168.1.100", RateLimitTier.AUTH);
        String keyIp2 = rateLimiterService.buildIpClientKey("192.168.1.200", RateLimitTier.AUTH);

        assertNotEquals(keyUser1, keyUser2);
        assertNotEquals(keyIp1, keyIp2);
        assertTrue(keyUser1.startsWith("rl:user:"));
        assertTrue(keyIp1.startsWith("rl:ip:"));
        assertTrue(keyUser1.endsWith(":financial"));
        assertTrue(keyIp1.endsWith(":auth"));
    }

    @Test
    @DisplayName("Endpoint-specific limits: configures different limits for AUTH, FINANCIAL, and GENERAL tiers")
    void tryAcquire_endpointSpecificLimits_configuresCorrectTiers() {
        assertEquals(10, properties.getConfigForTier(RateLimitTier.AUTH).getLimit());
        assertEquals(30, properties.getConfigForTier(RateLimitTier.FINANCIAL).getLimit());
        assertEquals(120, properties.getConfigForTier(RateLimitTier.GENERAL).getLimit());
    }

    @Test
    @DisplayName("Redis failure under FAIL_OPEN policy: allows request with degraded=true and no in-memory fallback")
    void tryAcquire_whenRedisUnavailable_failOpenPolicy_allowsRequestInDegradedMode() {
        properties.setFailurePolicy(RateLimitFailurePolicy.FAIL_OPEN);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any()))
                .thenThrow(new RedisConnectionFailureException("Connection refused to 127.0.0.1:6379"));

        RateLimitResult result = rateLimiterService.tryAcquire("rl:ip:10.0.0.1:auth", RateLimitTier.AUTH);

        assertTrue(result.isAllowed(), "Request must be allowed under FAIL_OPEN policy");
        assertTrue(result.isDegraded(), "Result must be marked as degraded");
        assertEquals(10L, result.getLimit());
    }

    @Test
    @DisplayName("Redis failure under FAIL_CLOSED policy: denies request with failure message")
    void tryAcquire_whenRedisUnavailable_failClosedPolicy_rejectsRequest() {
        properties.setFailurePolicy(RateLimitFailurePolicy.FAIL_CLOSED);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any()))
                .thenThrow(new RedisConnectionFailureException("Connection refused to 127.0.0.1:6379"));

        RateLimitResult result = rateLimiterService.tryAcquire("rl:ip:10.0.0.1:auth", RateLimitTier.AUTH);

        assertFalse(result.isAllowed(), "Request must be denied under FAIL_CLOSED policy");
        assertTrue(result.isDegraded(), "Result must be marked as degraded");
        assertNotNull(result.getErrorMessage());
        assertTrue(result.getErrorMessage().contains("rate limiting backend offline"));
    }

    @Test
    @DisplayName("Disabled rate limiter: always returns allowed without contacting Redis")
    void tryAcquire_whenRateLimiterDisabled_alwaysAllowed() {
        properties.setEnabled(false);

        RateLimitResult result = rateLimiterService.tryAcquire("rl:ip:10.0.0.1:auth", RateLimitTier.AUTH);

        assertTrue(result.isAllowed());
        assertEquals(Long.MAX_VALUE, result.getLimit());
    }
}

