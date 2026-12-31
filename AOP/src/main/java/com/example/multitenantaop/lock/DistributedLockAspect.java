package com.example.multitenantaop.lock;

import java.util.concurrent.TimeUnit;
import com.example.multitenantaop.config.LockProperties;
import com.example.multitenantaop.tenancy.TenantContext;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Aspect
@Component
@Order(10)
public class DistributedLockAspect {
    private static final Logger log = LoggerFactory.getLogger(DistributedLockAspect.class);
    private final RedissonClient redisson;
    private final LockProperties properties;
    private final LockKeyResolver keys;

    public DistributedLockAspect(RedissonClient redisson, LockProperties properties, LockKeyResolver keys) {
        this.redisson = redisson;
        this.properties = properties;
        this.keys = keys;
    }

    @Around("@annotation(annotation)")
    public Object lock(ProceedingJoinPoint joinPoint, DistributedLock annotation) throws Throwable {
        String key = keys.resolve(annotation.key(), ((MethodSignature) joinPoint.getSignature()).getMethod(),
                joinPoint.getArgs(), TenantContext.get());
        RLock lock = redisson.getLock(key);
        boolean acquired;
        try {
            acquired = lock.tryLock(properties.waitTime().toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new LockUnavailableException("Lock acquisition was interrupted", exception);
        } catch (RuntimeException exception) {
            throw new LockUnavailableException("Reservation lock service is unavailable", exception);
        }
        if (!acquired) {
            throw new LockBusyException();
        }
        try {
            return joinPoint.proceed();
        } finally {
            try {
                if (lock.isHeldByCurrentThread()) lock.unlock();
            } catch (RuntimeException exception) {
                log.warn("Could not release reservation lock; the Redis lease will expire ({})",
                        exception.getClass().getSimpleName());
            }
        }
    }
}
