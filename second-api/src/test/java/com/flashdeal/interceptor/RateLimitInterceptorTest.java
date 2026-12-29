package com.flashdeal.interceptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.flashdeal.annotation.RateLimit;
import com.flashdeal.config.RateLimitProperties;
import com.flashdeal.exception.RateLimitExceededException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;

@ExtendWith(MockitoExtension.class)
class RateLimitInterceptorTest {
    @Mock StringRedisTemplate redis;

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void fourthAttemptReturnsRoundedRetryAfter() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("7", "", List.of()));
        when(redis.execute(any(RedisScript.class), eq(List.of("flashdeal:ratelimit:seckill:7")),
                eq("5000"))).thenReturn(List.of(4L, 4_001L));
        var response = new MockHttpServletResponse();
        var handler = new HandlerMethod(new LimitedEndpoint(), "create");

        assertThrows(RateLimitExceededException.class, () -> new RateLimitInterceptor(redis,
                new RateLimitProperties(3, Duration.ofSeconds(5)))
                .preHandle(new MockHttpServletRequest(), response, handler));
        assertEquals("5", response.getHeader("Retry-After"));
    }

    static class LimitedEndpoint {
        @RateLimit
        public void create() {
        }
    }
}
