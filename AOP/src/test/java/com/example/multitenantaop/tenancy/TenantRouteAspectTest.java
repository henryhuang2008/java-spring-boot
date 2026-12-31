package com.example.multitenantaop.tenancy;

import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TenantRouteAspectTest {
    private final TenantRouteAspect aspect = new TenantRouteAspect();

    @AfterEach
    void clearContexts() {
        TenantContext.clear();
        TenantSelection.clear();
    }

    @Test
    void clearsRoutingContextAfterSuccess() throws Throwable {
        TenantSelection.set("tenant-a");
        ProceedingJoinPoint invocation = mock(ProceedingJoinPoint.class);
        when(invocation.proceed()).thenAnswer(ignored -> {
            assertEquals("tenant-a", TenantContext.get());
            return "done";
        });
        assertEquals("done", aspect.route(invocation));
        assertNull(TenantContext.get());
    }

    @Test
    void restoresPreviousContextAfterFailure() throws Throwable {
        TenantSelection.set("tenant-b");
        TenantContext.set("tenant-a");
        ProceedingJoinPoint invocation = mock(ProceedingJoinPoint.class);
        when(invocation.proceed()).thenAnswer(ignored -> {
            assertEquals("tenant-b", TenantContext.get());
            throw new IllegalStateException("forced failure");
        });
        assertThrows(IllegalStateException.class, () -> aspect.route(invocation));
        assertEquals("tenant-a", TenantContext.get());
    }
}
