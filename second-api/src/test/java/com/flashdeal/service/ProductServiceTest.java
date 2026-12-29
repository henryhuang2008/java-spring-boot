package com.flashdeal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.flashdeal.config.CacheProperties;
import com.flashdeal.config.ProductBloomIndex;
import com.flashdeal.exception.ResourceNotFoundException;
import com.flashdeal.mapper.ProductMapper;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {
    @Mock ProductMapper products;
    @Mock ProductBloomIndex bloom;
    @Mock StringRedisTemplate redis;
    @Mock RedissonClient redisson;
    @Mock RLock lock;
    @Mock ValueOperations<String, String> values;
    ProductService service;

    @BeforeEach
    void setUp() {
        service = new ProductService(products, bloom, redis, redisson, new ObjectMapper(),
                new CacheProperties(30, 15));
    }

    @Test
    void bloomNegativeAvoidsDatabaseAndRedis() {
        assertThrows(ResourceNotFoundException.class, () -> service.detail(99));
        verify(products, never()).selectById(99L);
        verify(redis, never()).opsForValue();
    }

    @Test
    void absentProductGetsTwoMinuteSentinelAndNextReadSkipsDatabase() throws Exception {
        String key = "flashdeal:cache:product:99";
        when(bloom.mightContain(99)).thenReturn(true);
        when(redis.opsForValue()).thenReturn(values);
        when(redisson.getLock("flashdeal:lock:product:99")).thenReturn(lock);
        when(lock.tryLock(2, TimeUnit.SECONDS)).thenReturn(true);
        when(values.get(key)).thenReturn(null, null, "NULL");

        assertThrows(ResourceNotFoundException.class, () -> service.detail(99));
        assertThrows(ResourceNotFoundException.class, () -> service.detail(99));

        verify(products).selectById(99L);
        verify(values).set(key, "NULL", Duration.ofMinutes(2));
        verify(lock).unlock();
    }
}
