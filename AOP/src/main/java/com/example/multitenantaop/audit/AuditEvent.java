package com.example.multitenantaop.audit;

import java.time.Instant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "audit_event")
public class AuditEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "actor_id", nullable = false)
    private String actorId;

    @Column(nullable = false)
    private String action;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "correlation_id")
    private String correlationId;

    protected AuditEvent() {}

    public AuditEvent(String actorId, String action, Long orderId, Instant occurredAt, String correlationId) {
        this.actorId = actorId;
        this.action = action;
        this.orderId = orderId;
        this.occurredAt = occurredAt;
        this.correlationId = correlationId;
    }

    public Long getId() { return id; }
    public String getActorId() { return actorId; }
    public String getAction() { return action; }
    public Long getOrderId() { return orderId; }
    public Instant getOccurredAt() { return occurredAt; }
    public String getCorrelationId() { return correlationId; }
}
