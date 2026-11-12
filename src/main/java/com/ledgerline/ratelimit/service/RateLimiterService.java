package com.ledgerline.ratelimit.service;

import com.ledgerline.ratelimit.config.RateLimitProperties;
import com.ledgerline.ratelimit.dto.RateLimitResult;
import com.ledgerline.ratelimit.enums.RateLimitFailurePolicy;
import com.ledgerline.ratelimit.enums.RateLimitTier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Service
public class RateLimiterService {

    private static final Logger log = LoggerFactory.getLogger(RateLimiterService.class);

    private static final String LUA_SLIDING_WINDOW_SCRIPT =
            "local key = KEYS[1]\n" +
            "local now = tonumber(ARGV[1])\n" +
            "local window = tonumber(ARGV[2])\n" +
            "local limit = tonumber(ARGV[3])\n" +
            "local member = ARGV[4]\n" +
            "local clearBefore = now - window\n" +
            "\n" +
            "redis.call('ZREMRANGEBYSCORE', key, '-inf', clearBefore)\n" +
            "local currentRequests = redis.call('ZCARD', key)\n" +
            "\n" +
            "if currentRequests < limit then\n" +
            "    redis.call('ZADD', key, now, member)\n" +
            "    redis.call('PEXPIRE', key, window)\n" +
            "    local remaining = limit - currentRequests - 1\n" +
            "    local resetSec = math.ceil(window / 1000)\n" +
            "    return {1, remaining, resetSec}\n" +
            "else\n" +
            "    local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')\n" +
            "    local retryAfter = 1\n" +
            "    if oldest and #oldest >= 2 then\n" +
            "        local oldestTime = tonumber(oldest[2])\n" +
            "        retryAfter = math.ceil((oldestTime + window - now) / 1000)\n" +
            "        if retryAfter < 1 then retryAfter = 1 end\n" +
            "    else\n" +
            "        retryAfter = math.ceil(window / 1000)\n" +
            "    end\n" +
            "    return {0, 0, retryAfter}\n" +
            "end";

    private final StringRedisTemplate redisTemplate;
    private final RateLimitProperties properties;
    private final RedisScript<List> redisScript;

    public RateLimiterService(StringRedisTemplate redisTemplate, RateLimitProperties properties) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.redisScript = new DefaultRedisScript<>(LUA_SLIDING_WINDOW_SCRIPT, List.class);
    }

    public RateLimitResult tryAcquire(String clientKey, RateLimitTier tier) {
        if (!properties.isEnabled()) {
            return RateLimitResult.allowed(Long.MAX_VALUE, Long.MAX_VALUE, 0);
        }

        RateLimitProperties.TierConfig config = properties.getConfigForTier(tier);
        long limit = config.getLimit();
        long windowMs = config.getWindowSeconds() * 1000L;
        long nowMs = Instant.now().toEpochMilli();
        String uniqueMember = nowMs + ":" + UUID.randomUUID();

        try {
            if (redisTemplate == null) {
                throw new IllegalStateException("RedisTemplate is not configured");
            }

            @SuppressWarnings("unchecked")
            List<Long> result = redisTemplate.execute(
                    redisScript,
                    Collections.singletonList(clientKey),
                    String.valueOf(nowMs),
                    String.valueOf(windowMs),
                    String.valueOf(limit),
                    uniqueMember
            );

            if (result != null && result.size() >= 3) {
                boolean allowed = result.get(0) == 1L;
                long remaining = result.get(1);
                long resetSeconds = result.get(2);

                if (allowed) {
                    return RateLimitResult.allowed(limit, remaining, resetSeconds);
                } else {
                    log.warn("Rate limit exceeded for key [{}], tier [{}]. Limit: {}, Retry-After: {}s",
                            clientKey, tier, limit, resetSeconds);
                    return RateLimitResult.denied(limit, resetSeconds);
                }
            }

            // Fallback if script result unexpected
            return RateLimitResult.allowed(limit, limit - 1, config.getWindowSeconds());

        } catch (Exception e) {
            log.error("Redis rate limiter connection failure for key [{}]: {}. Failure policy: {}",
                    clientKey, e.getMessage(), properties.getFailurePolicy());

            if (properties.getFailurePolicy() == RateLimitFailurePolicy.FAIL_OPEN) {
                log.warn("Allowing request under FAIL_OPEN rate limit policy despite Redis unavailability.");
                return RateLimitResult.degradedAllowed(limit);
            } else {
                log.error("Rejecting request under FAIL_CLOSED rate limit policy due to Redis unavailability.");
                return RateLimitResult.failedClosed(limit, "Service temporarily unavailable: rate limiting backend offline");
            }
        }
    }

    public String buildUserClientKey(UUID userId, RateLimitTier tier) {
        return "rl:user:" + userId + ":" + tier.name().toLowerCase();
    }

    public String buildIpClientKey(String clientIp, RateLimitTier tier) {
        return "rl:ip:" + clientIp + ":" + tier.name().toLowerCase();
    }
}

