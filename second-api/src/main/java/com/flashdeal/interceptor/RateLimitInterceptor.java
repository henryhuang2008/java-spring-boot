package com.flashdeal.interceptor;

import com.flashdeal.annotation.RateLimit;
import com.flashdeal.config.RateLimitProperties;
import com.flashdeal.exception.OrderUnavailableException;
import com.flashdeal.exception.RateLimitExceededException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class RateLimitInterceptor implements HandlerInterceptor {
    private static final String SCRIPT = """
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
            return {count, redis.call('PTTL', KEYS[1])}
            """;

    private final StringRedisTemplate redis;
    private final RateLimitProperties properties;
    private final DefaultRedisScript<List> script = new DefaultRedisScript<>(SCRIPT, List.class);

    public RateLimitInterceptor(StringRedisTemplate redis, RateLimitProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method) || !method.hasMethodAnnotation(RateLimit.class)) {
            return true;
        }
        String buyerId = SecurityContextHolder.getContext().getAuthentication().getName();
        String key = "flashdeal:ratelimit:seckill:" + buyerId;
        try {
            List<?> result = redis.execute(script, List.of(key),
                    Long.toString(properties.window().toMillis()));
            if (result == null || result.size() != 2) {
                throw new OrderUnavailableException("Rate limiting is temporarily unavailable.");
            }
            long count = ((Number) result.get(0)).longValue();
            if (count > properties.maxRequests()) {
                long remainingMillis = ((Number) result.get(1)).longValue();
                long retrySeconds = Math.max(1, (remainingMillis + 999) / 1000);
                response.setHeader("Retry-After", Long.toString(retrySeconds));
                throw new RateLimitExceededException();
            }
            return true;
        } catch (DataAccessException exception) {
            throw new OrderUnavailableException("Rate limiting is temporarily unavailable.", exception);
        }
    }
}
