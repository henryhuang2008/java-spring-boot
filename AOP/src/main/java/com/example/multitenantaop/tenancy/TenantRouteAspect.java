package com.example.multitenantaop.tenancy;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Aspect
@Component
@Order(0)
public class TenantRouteAspect {
    @Around("@annotation(com.example.multitenantaop.tenancy.TenantRoute)")
    public Object route(ProceedingJoinPoint joinPoint) throws Throwable {
        String tenantId = TenantSelection.get();
        if (tenantId == null) {
            throw new IllegalStateException("Validated tenant selection is required");
        }
        String previous = TenantContext.get();
        TenantContext.set(tenantId);
        try {
            return joinPoint.proceed();
        } finally {
            if (previous == null) TenantContext.clear();
            else TenantContext.set(previous);
        }
    }
}
