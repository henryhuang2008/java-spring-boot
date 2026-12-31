package com.example.multitenantaop.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RedissonConfig {
    @Bean(destroyMethod = "shutdown")
    RedissonClient redissonClient(RedisEndpointProperties redis, LockProperties lock) {
        Config config = new Config();
        config.useSingleServer()
                .setAddress("redis://" + redis.host() + ":" + redis.port())
                .setTimeout(Math.toIntExact(redis.commandTimeout().toMillis()))
                .setRetryAttempts(redis.retryAttempts());
        config.setLockWatchdogTimeout(lock.watchdog().toMillis());
        return Redisson.create(config);
    }
}
