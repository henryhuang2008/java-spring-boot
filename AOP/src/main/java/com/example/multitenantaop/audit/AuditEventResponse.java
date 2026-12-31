package com.example.multitenantaop.audit;

import java.time.Instant;

public record AuditEventResponse(Long id, String actorId, String action, Long orderId,
                                 Instant occurredAt, String correlationId) {
    public static AuditEventResponse from(AuditEvent event) {
        return new AuditEventResponse(event.getId(), event.getActorId(), event.getAction(),
                event.getOrderId(), event.getOccurredAt(), event.getCorrelationId());
    }
}
