package com.musictransfer.security;

import com.musictransfer.config.AppProperties;
import com.musictransfer.exception.ApiErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Simple fixed-window per-client rate limiter protecting API endpoints from request floods.
 */
@Component
public class RateLimitingFilter extends OncePerRequestFilter {

    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final Map<String, WindowCounter> counters = new ConcurrentHashMap<>();

    public RateLimitingFilter(AppProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        int limit = Math.max(10, properties.getSecurity().getRateLimitRequestsPerMinute());
        String key = resolveClientKey(request);
        long currentMinute = Instant.now().getEpochSecond() / 60;

        WindowCounter counter = counters.compute(key, (k, existing) -> {
            if (existing == null || existing.minuteBucket != currentMinute) {
                return new WindowCounter(currentMinute);
            }
            return existing;
        });

        int count = counter.count.incrementAndGet();
        if (count > limit) {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setHeader("Retry-After", "60");
            ApiErrorResponse error = new ApiErrorResponse(
                    Instant.now(),
                    HttpStatus.TOO_MANY_REQUESTS.value(),
                    HttpStatus.TOO_MANY_REQUESTS.getReasonPhrase(),
                    "API_RATE_LIMIT_EXCEEDED",
                    "Too many requests. Please wait a moment and try again.",
                    request.getRequestURI(),
                    Map.of()
            );
            response.getWriter().write(objectMapper.writeValueAsString(error));
            return;
        }

        filterChain.doFilter(request, response);
    }

    private String resolveClientKey(HttpServletRequest request) {
        if (request.getSession(false) != null) {
            return "session:" + request.getSession(false).getId();
        }
        return "ip:" + request.getRemoteAddr();
    }

    private static final class WindowCounter {
        private final long minuteBucket;
        private final AtomicInteger count = new AtomicInteger(0);

        private WindowCounter(long minuteBucket) {
            this.minuteBucket = minuteBucket;
        }
    }
}
