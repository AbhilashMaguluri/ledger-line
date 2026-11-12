package com.ledgerline.ratelimit.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerline.common.response.ApiResponse;
import com.ledgerline.ratelimit.config.RateLimitProperties;
import com.ledgerline.ratelimit.dto.RateLimitResult;
import com.ledgerline.ratelimit.enums.RateLimitTier;
import com.ledgerline.ratelimit.service.RateLimiterService;
import com.ledgerline.security.UserPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Component
public class RateLimitingFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitingFilter.class);
    private static final AntPathMatcher pathMatcher = new AntPathMatcher();

    public static final String HEADER_LIMIT = "X-RateLimit-Limit";
    public static final String HEADER_REMAINING = "X-RateLimit-Remaining";
    public static final String HEADER_RESET = "X-RateLimit-Reset";
    public static final String HEADER_RETRY_AFTER = "Retry-After";
    public static final String HEADER_STATUS = "X-RateLimit-Status";

    private final RateLimiterService rateLimiterService;
    private final RateLimitProperties properties;
    private final ObjectMapper objectMapper;

    public RateLimitingFilter(RateLimiterService rateLimiterService,
                              RateLimitProperties properties,
                              ObjectMapper objectMapper) {
        this.rateLimiterService = rateLimiterService;
        this.properties = properties;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        // Exclude non-API routes, health checks, and API docs
        return !path.startsWith("/api")
                || path.startsWith("/api/health")
                || path.startsWith("/v3/api-docs")
                || path.startsWith("/swagger-ui");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        if (!properties.isEnabled()) {
            filterChain.doFilter(request, response);
            return;
        }

        RateLimitTier tier = determineTier(request);
        String clientKey = resolveClientKey(request, tier);

        RateLimitResult result = rateLimiterService.tryAcquire(clientKey, tier);

        // Populate standard rate limit response headers
        response.setHeader(HEADER_LIMIT, String.valueOf(result.getLimit()));
        response.setHeader(HEADER_REMAINING, String.valueOf(Math.max(0, result.getRemaining())));
        response.setHeader(HEADER_RESET, String.valueOf(result.getResetSeconds()));

        if (result.isDegraded() && result.isAllowed()) {
            response.setHeader(HEADER_STATUS, "bypass-redis-unavailable");
        }

        if (result.isAllowed()) {
            filterChain.doFilter(request, response);
            return;
        }

        // Rate limit exceeded (or failed closed)
        response.setHeader(HEADER_RETRY_AFTER, String.valueOf(result.getResetSeconds()));

        int statusCode = (result.isDegraded() && result.getErrorMessage() != null && result.getErrorMessage().contains("offline"))
                ? HttpStatus.SERVICE_UNAVAILABLE.value()
                : HttpStatus.TOO_MANY_REQUESTS.value();

        response.setStatus(statusCode);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        String message = result.getErrorMessage() != null
                ? result.getErrorMessage()
                : String.format("Rate limit exceeded for %s operations. Please try again in %d seconds.",
                tier.name().toLowerCase(), result.getResetSeconds());

        ApiResponse<Void> errorResponse = ApiResponse.error(message);
        response.getWriter().write(objectMapper.writeValueAsString(errorResponse));
    }

    public RateLimitTier determineTier(HttpServletRequest request) {
        String path = request.getRequestURI();
        String method = request.getMethod();

        // 1. Auth Tier (strict limits)
        if ("POST".equalsIgnoreCase(method)) {
            if (pathMatcher.match("/api/auth/register", path) || pathMatcher.match("/api/auth/login", path)) {
                return RateLimitTier.AUTH;
            }
        }

        // 2. Financial Tier (critical write transactions)
        if ("POST".equalsIgnoreCase(method)) {
            if (pathMatcher.match("/api/deposits", path)
                    || pathMatcher.match("/api/admin/deposits/*/approve", path)
                    || pathMatcher.match("/api/admin/deposits/*/reject", path)
                    || pathMatcher.match("/api/withdrawals", path)
                    || pathMatcher.match("/api/transfers", path)) {
                return RateLimitTier.FINANCIAL;
            }
        }

        // 3. General Tier (all other endpoints)
        return RateLimitTier.GENERAL;
    }

    public String resolveClientKey(HttpServletRequest request, RateLimitTier tier) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated() && authentication.getPrincipal() instanceof UserPrincipal principal) {
            UUID userId = principal.getId();
            return rateLimiterService.buildUserClientKey(userId, tier);
        }

        String clientIp = extractClientIp(request);
        return rateLimiterService.buildIpClientKey(clientIp, tier);
    }

    public String extractClientIp(HttpServletRequest request) {
        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isBlank()) {
            String[] ips = xForwardedFor.split(",");
            String clientIp = ips[0].trim();
            if (!clientIp.isBlank()) {
                return clientIp;
            }
        }

        String xRealIp = request.getHeader("X-Real-IP");
        if (xRealIp != null && !xRealIp.isBlank()) {
            return xRealIp.trim();
        }

        return request.getRemoteAddr() != null ? request.getRemoteAddr().trim() : "unknown";
    }
}

