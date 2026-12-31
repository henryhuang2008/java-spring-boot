package com.example.multitenantaop.audit;

import java.time.Instant;
import java.util.UUID;
import com.example.multitenantaop.order.ReservationResult;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Aspect
@Component
@Order(200)
public class AuditAspect {
    private final AuditEventRepository events;

    public AuditAspect(AuditEventRepository events) { this.events = events; }

    @Around("@annotation(annotation)")
    public Object audit(ProceedingJoinPoint joinPoint, AuditedAction annotation) throws Throwable {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Audit advice requires an active transaction");
        }
        Object result = joinPoint.proceed();
        if (!(result instanceof ReservationResult reservation)) {
            throw new IllegalStateException("Audited reservation must return a ReservationResult");
        }
        if (reservation.newlyReserved()) {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication == null || !authentication.isAuthenticated()) {
                throw new IllegalStateException("Authenticated actor is required for audit");
            }
            events.save(new AuditEvent(authentication.getName(), annotation.action(),
                    reservation.order().id(), Instant.now(), correlationId()));
        }
        return result;
    }

    private String correlationId() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            HttpServletRequest request = attributes.getRequest();
            String supplied = request.getHeader("X-Correlation-Id");
            if (supplied != null && supplied.matches("[A-Za-z0-9_-]{1,100}")) return supplied;
        }
        return UUID.randomUUID().toString();
    }
}
