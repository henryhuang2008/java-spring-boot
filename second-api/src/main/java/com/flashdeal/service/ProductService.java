package com.flashdeal.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flashdeal.dto.PageResponse;
import com.flashdeal.dto.ProductResponse;
import com.flashdeal.config.CacheProperties;
import com.flashdeal.config.ProductBloomIndex;
import com.flashdeal.entity.Product;
import com.flashdeal.exception.CacheUnavailableException;
import com.flashdeal.exception.ResourceNotFoundException;
import com.flashdeal.mapper.ProductMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.RedisException;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class ProductService {
    private static final String NULL_MARKER = "NULL";
    private static final Duration MISSING_TTL = Duration.ofMinutes(2);

    private final ProductMapper products;
    private final ProductBloomIndex bloom;
    private final StringRedisTemplate redis;
    private final RedissonClient redisson;
    private final ObjectMapper json;
    private final CacheProperties cache;

    public ProductService(ProductMapper products, ProductBloomIndex bloom, StringRedisTemplate redis,
                          RedissonClient redisson, ObjectMapper json, CacheProperties cache) {
        this.products = products;
        this.bloom = bloom;
        this.redis = redis;
        this.redisson = redisson;
        this.json = json.copy().registerModule(new JavaTimeModule());
        this.cache = cache;
    }

    public PageResponse<ProductResponse> list(long pageNumber, long pageSize) {
        Page<Product> page = new Page<>(pageNumber, pageSize);
        products.selectPage(page, Wrappers.<Product>lambdaQuery()
                .orderByDesc(Product::getCreatedAt).orderByDesc(Product::getId));
        Page<ProductResponse> responses = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        responses.setRecords(page.getRecords().stream().map(this::response).toList());
        return PageResponse.from(responses);
    }

    public ProductResponse detail(long id) {
        try {
            if (!bloom.mightContain(id)) {
                throw new ResourceNotFoundException("Product not found.");
            }
            String key = "flashdeal:cache:product:" + id;
            String cached = redis.opsForValue().get(key);
            if (cached != null) {
                return cachedResponse(cached);
            }
            RLock lock = redisson.getLock("flashdeal:lock:product:" + id);
            boolean acquired = lock.tryLock(2, TimeUnit.SECONDS);
            if (!acquired) {
                throw new CacheUnavailableException(null);
            }
            try {
                cached = redis.opsForValue().get(key);
                if (cached != null) {
                    return cachedResponse(cached);
                }
                Product product = products.selectById(id);
                if (product == null) {
                    redis.opsForValue().set(key, NULL_MARKER, MISSING_TTL);
                    throw new ResourceNotFoundException("Product not found.");
                }
                ProductResponse response = response(product);
                long ttlMinutes = cache.productTtlMinutes()
                        + ThreadLocalRandom.current().nextInt(cache.productJitterMinutes());
                redis.opsForValue().set(key, json.writeValueAsString(response), Duration.ofMinutes(ttlMinutes));
                return response;
            } finally {
                lock.unlock();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new CacheUnavailableException(exception);
        } catch (DataAccessException | RedisException exception) {
            throw new CacheUnavailableException(exception);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Product cache JSON could not be processed.", exception);
        }
    }

    private ProductResponse cachedResponse(String cached) throws JsonProcessingException {
        if (NULL_MARKER.equals(cached)) {
            throw new ResourceNotFoundException("Product not found.");
        }
        return json.readValue(cached, ProductResponse.class);
    }

    private ProductResponse response(Product product) {
        return new ProductResponse(product.getId(), product.getName(), product.getDescription(),
                product.getOriginalPrice(), product.getFlashPrice(),
                product.getStartTime(), product.getEndTime());
    }
}
