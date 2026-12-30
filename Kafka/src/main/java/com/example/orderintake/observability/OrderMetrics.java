package com.example.orderintake.observability;

import com.example.orderintake.capacity.CapacityManager;
import com.example.orderintake.admission.KafkaBacklogMonitor;
import com.example.orderintake.admission.OrderAdmission;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class OrderMetrics {
    public OrderMetrics(MeterRegistry registry, CapacityManager capacity, KafkaBacklogMonitor backlog,
            OrderAdmission admission) {
        String instance = capacity.status().instanceId();
        Gauge.builder("orders.budget.desired.tps", capacity,
                        manager -> number(manager.status().desiredTps()))
                .tag("instance", instance).register(registry);
        Gauge.builder("orders.budget.applied.tps", capacity,
                        manager -> manager.status().localTps())
                .tag("instance", instance).register(registry);
        Gauge.builder("orders.budget.refresh.age.seconds", capacity, manager -> {
                    Instant refreshedAt = manager.status().refreshedAt();
                    return refreshedAt == null ? Double.POSITIVE_INFINITY
                            : Math.max(0, Duration.between(refreshedAt, Instant.now()).toSeconds());
                }).tag("instance", instance).register(registry);
        Gauge.builder("orders.budget.fresh", capacity, manager -> manager.status().fresh() ? 1 : 0)
                .tag("instance", instance).register(registry);
        Gauge.builder("orders.admission.open", admission, control -> control.isOpen() ? 1 : 0)
                .tag("instance", instance).register(registry);
        Gauge.builder("orders.primary.lag", backlog, monitor -> value(monitor.snapshot(), 0))
                .tag("instance", instance).register(registry);
        Gauge.builder("orders.retry.lag", backlog, monitor -> value(monitor.snapshot(), 1))
                .tag("instance", instance).register(registry);
        Gauge.builder("orders.pending.oldest.age.seconds", backlog,
                        monitor -> value(monitor.snapshot(), 2))
                .tag("instance", instance).register(registry);
        Gauge.builder("orders.dlt.records", backlog, monitor -> value(monitor.snapshot(), 3))
                .tag("instance", instance).register(registry);
    }

    private static double number(Integer value) {
        return value == null ? Double.NaN : value;
    }

    private static double value(KafkaBacklogMonitor.Snapshot snapshot, int field) {
        if (snapshot == null) {
            return Double.NaN;
        }
        return switch (field) {
            case 0 -> snapshot.primaryLag();
            case 1 -> snapshot.retryLag();
            case 2 -> snapshot.oldestPendingAge().toSeconds();
            default -> snapshot.dltCount();
        };
    }
}
