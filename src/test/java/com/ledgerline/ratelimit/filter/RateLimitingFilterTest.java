package com.ledgerline.ratelimit.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerline.ratelimit.config.RateLimitProperties;
import com.ledgerline.ratelimit.dto.RateLimitResult;
import com.ledgerline.ratelimit.enums.RateLimitTier;
import com.ledgerline.ratelimit.service.RateLimiterService;
import com.ledgerline.security.UserPrincipal;
import com.ledgerline.users.enums.UserRole;
import com.ledgerline.users.enums.UserStatus;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RateLimitingFilterTest {

    @Mock
    private RateLimiterService rateLimiterService;

    @Mock
    private FilterChain filterChain;

    private RateLimitProperties properties;
    private ObjectMapper objectMapper;
    private RateLimitingFilter filter;

    @BeforeEach
    void setUp() {
        properties = new RateLimitProperties();
        properties.setEnabled(true);
        objectMapper = new ObjectMapper().findAndRegisterModules();
        filter = new RateLimitingFilter(rateLimiterService, properties, objectMapper);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Allowed request: sets X-RateLimit headers and invokes filter chain")
    void filter_whenAllowed_setsHeadersAndPassesThrough() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setRemoteAddr("203.0.113.195");
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(rateLimiterService.buildIpClientKey("203.0.113.195", RateLimitTier.AUTH))
                .thenReturn("rl:ip:203.0.113.195:auth");
        when(rateLimiterService.tryAcquire("rl:ip:203.0.113.195:auth", RateLimitTier.AUTH))
                .thenReturn(RateLimitResult.allowed(10, 9, 60));

        filter.doFilter(request, response, filterChain);

        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("10", response.getHeader("X-RateLimit-Limit"));
        assertEquals("9", response.getHeader("X-RateLimit-Remaining"));
        assertEquals("60", response.getHeader("X-RateLimit-Reset"));
        assertNull(response.getHeader("Retry-After"));
        verify(filterChain, times(1)).doFilter(request, response);
    }

    @Test
    @DisplayName("Exceeded limit: returns HTTP 429 Too Many Requests, Retry-After header, and blocks filter chain")
    void filter_whenLimitExceeded_returns429AndHaultsChain() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/register");
        request.setRemoteAddr("198.51.100.1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(rateLimiterService.buildIpClientKey("198.51.100.1", RateLimitTier.AUTH))
                .thenReturn("rl:ip:198.51.100.1:auth");
        when(rateLimiterService.tryAcquire("rl:ip:198.51.100.1:auth", RateLimitTier.AUTH))
                .thenReturn(RateLimitResult.denied(10, 45));

        filter.doFilter(request, response, filterChain);

        assertEquals(429, response.getStatus());
        assertEquals("10", response.getHeader("X-RateLimit-Limit"));
        assertEquals("0", response.getHeader("X-RateLimit-Remaining"));
        assertEquals("45", response.getHeader("X-RateLimit-Reset"));
        assertEquals("45", response.getHeader("Retry-After"));
        assertTrue(response.getContentAsString().contains("Rate limit exceeded"));
        verify(filterChain, never()).doFilter(request, response);
    }

    @Test
    @DisplayName("Authenticated client: uses User ID instead of IP to avoid blocking shared NAT/proxy users")
    void filter_whenAuthenticated_usesUserIdKey() throws ServletException, IOException {
        UUID userId = UUID.randomUUID();
        UserPrincipal principal = new UserPrincipal(
                userId, "user@ledgerline.com", "hash", UserRole.ROLE_USER, UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_USER"))
        );
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/deposits");
        request.setRemoteAddr("198.51.100.1"); // Shared corporate gateway IP
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(rateLimiterService.buildUserClientKey(userId, RateLimitTier.FINANCIAL))
                .thenReturn("rl:user:" + userId + ":financial");
        when(rateLimiterService.tryAcquire("rl:user:" + userId + ":financial", RateLimitTier.FINANCIAL))
                .thenReturn(RateLimitResult.allowed(30, 29, 60));

        filter.doFilter(request, response, filterChain);

        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("30", response.getHeader("X-RateLimit-Limit"));
        assertEquals("29", response.getHeader("X-RateLimit-Remaining"));
        verify(rateLimiterService, times(1)).buildUserClientKey(userId, RateLimitTier.FINANCIAL);
        verify(rateLimiterService, never()).buildIpClientKey(any(), any());
        verify(filterChain, times(1)).doFilter(request, response);
    }

    @Test
    @DisplayName("Excluded routes: health checks bypass rate limiting completely")
    void filter_whenExcludedHealthEndpoint_bypassesFilter() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/health");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        verify(rateLimiterService, never()).tryAcquire(any(), any());
        verify(filterChain, times(1)).doFilter(request, response);
    }

    @Test
    @DisplayName("Redis degraded FAIL_OPEN: passes request with X-RateLimit-Status: bypass-redis-unavailable")
    void filter_whenRedisUnavailable_failOpen_setsBypassHeader() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/transfers");
        request.setRemoteAddr("198.51.100.1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(rateLimiterService.buildIpClientKey("198.51.100.1", RateLimitTier.FINANCIAL))
                .thenReturn("rl:ip:198.51.100.1:financial");
        when(rateLimiterService.tryAcquire("rl:ip:198.51.100.1:financial", RateLimitTier.FINANCIAL))
                .thenReturn(RateLimitResult.degradedAllowed(30));

        filter.doFilter(request, response, filterChain);

        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("bypass-redis-unavailable", response.getHeader("X-RateLimit-Status"));
        verify(filterChain, times(1)).doFilter(request, response);
    }

    @Test
    @DisplayName("Redis degraded FAIL_CLOSED: returns HTTP 503 and halts filter chain")
    void filter_whenRedisUnavailable_failClosed_returns503() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/transfers");
        request.setRemoteAddr("198.51.100.1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(rateLimiterService.buildIpClientKey("198.51.100.1", RateLimitTier.FINANCIAL))
                .thenReturn("rl:ip:198.51.100.1:financial");
        when(rateLimiterService.tryAcquire("rl:ip:198.51.100.1:financial", RateLimitTier.FINANCIAL))
                .thenReturn(RateLimitResult.failedClosed(30, "Service temporarily unavailable: rate limiting backend offline"));

        filter.doFilter(request, response, filterChain);

        assertEquals(HttpServletResponse.SC_SERVICE_UNAVAILABLE, response.getStatus());
        assertTrue(response.getContentAsString().contains("rate limiting backend offline"));
        verify(filterChain, never()).doFilter(request, response);
    }

    @Test
    @DisplayName("Client IP extraction: prioritizes first IP from X-Forwarded-For header")
    void extractClientIp_prioritizesXForwardedFor() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", "203.0.113.195, 70.41.3.18, 150.172.238.178");
        request.setRemoteAddr("10.0.0.1");

        String ip = filter.extractClientIp(request);

        assertEquals("203.0.113.195", ip);
    }
}

