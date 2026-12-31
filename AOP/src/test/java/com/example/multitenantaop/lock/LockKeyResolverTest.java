package com.example.multitenantaop.lock;

import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LockKeyResolverTest {
    private final LockKeyResolver resolver = new LockKeyResolver();
    private final Method method = Sample.class.getMethod("reserve", Long.class);

    LockKeyResolverTest() throws NoSuchMethodException {}

    @Test
    void includesTenantAndRejectsUnsafeOrUnknownKeys() {
        assertEquals("lock:v1:tenant-a:order:7",
                resolver.resolve("'order:' + #orderId", method, new Object[] {7L}, "tenant-a"));
        assertThrows(IllegalArgumentException.class,
                () -> resolver.resolve("'order:' + #missing", method, new Object[] {7L}, "tenant-a"));
        assertThrows(IllegalArgumentException.class,
                () -> resolver.resolve("''", method, new Object[] {7L}, "tenant-a"));
        assertThrows(IllegalArgumentException.class,
                () -> resolver.resolve("'bad / key'", method, new Object[] {7L}, "tenant-a"));
    }

    public static class Sample {
        @DistributedLock(key = "'order:' + #orderId")
        public void reserve(Long orderId) {}
    }
}
