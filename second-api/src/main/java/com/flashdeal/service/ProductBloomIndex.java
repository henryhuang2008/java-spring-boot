package com.flashdeal.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.flashdeal.entity.Product;
import com.flashdeal.exception.CacheUnavailableException;
import com.flashdeal.mapper.ProductMapper;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RedissonClient;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;

@Configuration
public class ProductBloomIndex {
    private final RBloomFilter<Long> filter;
    private final ProductMapper products;
    private volatile boolean ready;

    public ProductBloomIndex(RedissonClient redisson, ProductMapper products) {
        this.filter = redisson.getBloomFilter("flashdeal:bloom:product:ids");
        this.products = products;
    }

    @Bean
    @Order(1)
    ApplicationRunner populateProductBloomFilter() {
        return args -> {
            var ids = products.selectObjs(Wrappers.<Product>query().select("id"));
            filter.tryInit(Math.max(1_000L, ids.size() * 2L), 0.01);
            for (Object id : ids) {
                filter.add(((Number) id).longValue());
            }
            ready = true;
        };
    }

    public boolean mightContain(long id) {
        if (!ready) {
            throw new CacheUnavailableException(null);
        }
        return filter.contains(id);
    }
}
