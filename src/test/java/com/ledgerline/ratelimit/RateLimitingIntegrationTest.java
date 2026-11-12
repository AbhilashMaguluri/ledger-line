package com.ledgerline.ratelimit;

import com.ledgerline.ratelimit.dto.RateLimitResult;
import com.ledgerline.ratelimit.enums.RateLimitTier;
import com.ledgerline.ratelimit.service.RateLimiterService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class RateLimitingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private RateLimiterService rateLimiterService;

    @Test
    @DisplayName("Integration: allowed login request sets rate limit headers and completes authentication check")
    void login_whenWithinRateLimit_setsHeaders() throws Exception {
        when(rateLimiterService.buildIpClientKey(any(), eq(RateLimitTier.AUTH)))
                .thenReturn("rl:ip:127.0.0.1:auth");
        when(rateLimiterService.tryAcquire(eq("rl:ip:127.0.0.1:auth"), eq(RateLimitTier.AUTH)))
                .thenReturn(RateLimitResult.allowed(10, 9, 60));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nonexistent@ledgerline.com\",\"password\":\"WrongPass123!\"}"))
                .andExpect(header().string("X-RateLimit-Limit", "10"))
                .andExpect(header().string("X-RateLimit-Remaining", "9"))
                .andExpect(header().string("X-RateLimit-Reset", "60"))
                // Request reaches authentication manager (401 because bad credentials, not 429)
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Integration: exceeded rate limit returns HTTP 429 Too Many Requests with Retry-After")
    void login_whenRateLimitExceeded_returns429TooManyRequests() throws Exception {
        when(rateLimiterService.buildIpClientKey(any(), eq(RateLimitTier.AUTH)))
                .thenReturn("rl:ip:127.0.0.1:auth");
        when(rateLimiterService.tryAcquire(eq("rl:ip:127.0.0.1:auth"), eq(RateLimitTier.AUTH)))
                .thenReturn(RateLimitResult.denied(10, 55));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@ledgerline.com\",\"password\":\"SomePassword123!\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("X-RateLimit-Limit", "10"))
                .andExpect(header().string("X-RateLimit-Remaining", "0"))
                .andExpect(header().string("X-RateLimit-Reset", "55"))
                .andExpect(header().string("Retry-After", "55"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Rate limit exceeded")));
    }

    @Test
    @DisplayName("Integration: public health check is excluded from rate limiting")
    void healthCheck_isExcludedFromRateLimiting() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-RateLimit-Limit"))
                .andExpect(header().doesNotExist("X-RateLimit-Remaining"));
    }

    @Test
    @DisplayName("Integration: Redis unavailable with FAIL_OPEN sets bypass header and executes normally")
    void redisUnavailable_withFailOpen_setsBypassHeader() throws Exception {
        when(rateLimiterService.buildIpClientKey(any(), eq(RateLimitTier.AUTH)))
                .thenReturn("rl:ip:127.0.0.1:auth");
        when(rateLimiterService.tryAcquire(eq("rl:ip:127.0.0.1:auth"), eq(RateLimitTier.AUTH)))
                .thenReturn(RateLimitResult.degradedAllowed(10));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nonexistent@ledgerline.com\",\"password\":\"WrongPass123!\"}"))
                .andExpect(header().string("X-RateLimit-Status", "bypass-redis-unavailable"))
                .andExpect(status().isUnauthorized());
    }
}

