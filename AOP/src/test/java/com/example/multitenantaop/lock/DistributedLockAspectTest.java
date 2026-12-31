package com.example.multitenantaop.lock;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import com.example.multitenantaop.config.LockProperties;
import com.example.multitenantaop.tenancy.TenantContext;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DistributedLockAspectTest {
    @AfterEach
    void clearTenant() { TenantContext.clear(); }

    @Test
    void doesNotUnlockWhenOwnershipWasLost() throws Throwable {
        var fixture = new Fixture();
        when(fixture.lock.tryLock(anyLong(), eq(TimeUnit.MILLISECONDS))).thenReturn(true);
        when(fixture.lock.isHeldByCurrentThread()).thenReturn(false);
        when(fixture.joinPoint.proceed()).thenReturn("done");
        assertEquals("done", fixture.aspect.lock(fixture.joinPoint, fixture.annotation));
        verify(fixture.lock, never()).unlock();
    }

    @Test
    void contentionDoesNotInvokeBusinessMethod() throws Throwable {
        var fixture = new Fixture();
        when(fixture.lock.tryLock(anyLong(), eq(TimeUnit.MILLISECONDS))).thenReturn(false);
        assertThrows(LockBusyException.class, () -> fixture.aspect.lock(fixture.joinPoint, fixture.annotation));
        verify(fixture.joinPoint, never()).proceed();
    }

    private static class Fixture {
        final RedissonClient redisson = mock(RedissonClient.class);
        final RLock lock = mock(RLock.class);
        final ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
        final MethodSignature signature = mock(MethodSignature.class);
        final DistributedLockAspect aspect = new DistributedLockAspect(redisson,
                new LockProperties(Duration.ofMillis(50), Duration.ofSeconds(30)), new LockKeyResolver());
        final DistributedLock annotation;

        Fixture() throws NoSuchMethodException {
            TenantContext.set("tenant-a");
            Method method = LockKeyResolverTest.Sample.class.getMethod("reserve", Long.class);
            annotation = method.getAnnotation(DistributedLock.class);
            when(signature.getMethod()).thenReturn(method);
            when(joinPoint.getSignature()).thenReturn(signature);
            when(joinPoint.getArgs()).thenReturn(new Object[] {7L});
            when(redisson.getLock("lock:v1:tenant-a:order:7")).thenReturn(lock);
        }
    }
}
