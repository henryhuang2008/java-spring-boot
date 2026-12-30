package orderintake.service;

import orderintake.repository.CapacityStore;

import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class CapacityManager {
    private static final Logger logger = LoggerFactory.getLogger(CapacityManager.class);
    private static final Duration STALE_AFTER = Duration.ofSeconds(30);
    private static final Duration PAUSE_WHEN_CLOSED = Duration.ofSeconds(1);

    private final CapacityStore store;
    private final RateLimiterRegistry registry;
    private final int maxReplicas;
    private final String instanceId;
    private final Clock clock;
    private boolean processingReplica = true;
    private final ReentrantLock refreshLock = new ReentrantLock();
    private final AtomicReference<AppliedBudget> applied = new AtomicReference<>();

    @Autowired
    public CapacityManager(CapacityStore store, RateLimiterRegistry registry,
            @Value("${orders.capacity.max-replicas}") int maxReplicas,
            @Value("${orders.instance-id}") String instanceId) {
        this(store, registry, maxReplicas, instanceId, Clock.systemUTC());
    }

    CapacityManager(CapacityStore store, RateLimiterRegistry registry,
            int maxReplicas, String instanceId, Clock clock) {
        this.store = store;
        this.registry = registry;
        this.maxReplicas = maxReplicas;
        this.instanceId = instanceId;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        refresh();
    }

    public CapacityManager(CapacityStore store, RateLimiterRegistry registry,
            int maxReplicas, String instanceId, boolean processingReplica) {
        this(store, registry, maxReplicas, instanceId, Clock.systemUTC());
        this.processingReplica = processingReplica;
    }

    // Periodic refresh also supplies the API with the current desired budget.

    @Scheduled(fixedDelayString = "${orders.capacity.refresh-interval-ms:5000}")
    public void scheduledRefresh() {
        try {
            refresh();
        } catch (DataAccessException exception) {
            logger.warn("Fleet budget refresh failed. Database writes pause after 30 seconds without a fresh value.");
        }
    }

    public void refresh() {
        refreshLock.lock();
        try {
            int desiredTps = store.desiredTps();
            if (desiredTps != 0 && desiredTps < maxReplicas) {
                throw new IllegalStateException("Fleet budget is smaller than the replica count");
            }
            AppliedBudget previous = applied.get();
            RateLimiter limiter = previous == null ? null : previous.limiter();
            if (desiredTps > 0 && (previous == null || previous.desiredTps() != desiredTps)) {
                int localTps = desiredTps / maxReplicas;
                RateLimiterConfig config = RateLimiterConfig.custom()
                        .limitForPeriod(1)
                        .limitRefreshPeriod(Duration.ofNanos(Math.ceilDiv(1_000_000_000L, localTps)))
                        .timeoutDuration(Duration.ZERO)
                        .build();
                limiter = RateLimiter.of("order-writes", config);
                registry.replace("order-writes", limiter);
            }
            Instant refreshedAt = clock.instant();
            int localTps = processingReplica ? desiredTps / maxReplicas : 0;
            if (processingReplica) {
                store.recordApplied(instanceId, desiredTps, localTps, refreshedAt);
            }
            applied.set(new AppliedBudget(desiredTps, localTps, refreshedAt, limiter));
        } finally {
            refreshLock.unlock();
        }
    }

    public void update(int desiredTps) {
        if (desiredTps < 0 || (desiredTps > 0 && desiredTps < maxReplicas)) {
            throw new IllegalArgumentException("Fleet TPS must be zero or at least " + maxReplicas);
        }
        store.updateDesiredTps(desiredTps);
        refresh();
    }

    public boolean acquirePermission() {
        AppliedBudget budget = applied.get();
        return processingReplica && isFresh(budget) && budget.desiredTps() > 0
                && budget.limiter().acquirePermission();
    }

    public Duration capacityPause() {
        AppliedBudget budget = applied.get();
        return isFresh(budget) && budget.desiredTps() > 0
                ? budget.limiter().getRateLimiterConfig().getLimitRefreshPeriod()
                : PAUSE_WHEN_CLOSED;
    }

    public BudgetStatus status() {
        AppliedBudget budget = applied.get();
        return new BudgetStatus(instanceId,
                budget == null ? null : budget.desiredTps(),
                budget == null ? 0 : budget.localTps(),
                maxReplicas,
                budget == null ? null : budget.refreshedAt(),
                isFresh(budget));
    }

    public java.util.List<ReportedReplica> reportedReplicas() {
        return store.recentReplicas().stream().map(replica -> {
            long ageSeconds = Math.max(0,
                    Duration.between(replica.refreshedAt(), clock.instant()).toSeconds());
            return new ReportedReplica(replica.instanceId(), replica.desiredTps(), replica.localTps(),
                    replica.refreshedAt(), ageSeconds, ageSeconds <= STALE_AFTER.toSeconds());
        }).toList();
    }

    private boolean isFresh(AppliedBudget budget) {
        return budget != null && Duration.between(budget.refreshedAt(), clock.instant()).compareTo(STALE_AFTER) <= 0;
    }

    private record AppliedBudget(int desiredTps, int localTps, Instant refreshedAt, RateLimiter limiter) {
    }

    public record BudgetStatus(String instanceId, Integer desiredTps, int localTps, int maxReplicas,
            Instant refreshedAt, boolean fresh) {
    }

    public record ReportedReplica(String instanceId, int desiredTps, int localTps,
            Instant refreshedAt, long refreshAgeSeconds, boolean fresh) {
    }
}
