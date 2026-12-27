package com.example.expensetracker.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.RedisSerializer;

@Configuration
@EnableCaching
@EnableConfigurationProperties(SummaryCacheProperties.class)
public class SummaryCacheConfig implements CachingConfigurer {
    private static final Logger logger = LoggerFactory.getLogger(SummaryCacheConfig.class);
    private final SummaryCacheProperties properties;
    private final RedisConnectionFactory connectionFactory;

    public SummaryCacheConfig(SummaryCacheProperties properties, RedisConnectionFactory connectionFactory) {
        this.properties = properties;
        this.connectionFactory = connectionFactory;
    }

    @Bean
    @Override
    public CacheManager cacheManager() {
        if (!properties.enabled()) {
            return new NoOpCacheManager();
        }
        var defaults = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(properties.ttl())
                .disableCachingNullValues()
                .prefixCacheNameWith("budget-summary:v1:")
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(RedisSerializer.json()));
        return RedisCacheManager.builder(connectionFactory).cacheDefaults(defaults).build();
    }

    @Override
    public CacheErrorHandler errorHandler() {
        return new CacheErrorHandler() {
            @Override public void handleCacheGetError(RuntimeException exception, Cache cache, Object key) {
                logger.warn("Cache read unavailable for {}", cache.getName());
            }
            @Override public void handleCachePutError(RuntimeException exception, Cache cache, Object key, Object value) {
                logger.warn("Cache write unavailable for {}", cache.getName());
            }
            @Override public void handleCacheEvictError(RuntimeException exception, Cache cache, Object key) {
                logger.warn("Cache eviction unavailable for {}", cache.getName());
            }
            @Override public void handleCacheClearError(RuntimeException exception, Cache cache) {
                logger.warn("Cache clear unavailable for {}", cache.getName());
            }
        };
    }
}
