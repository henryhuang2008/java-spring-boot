package orderintake.service;

import orderintake.repository.CapacityStore;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class CapacityManagerTest {
    @Test
    void pausesOnZeroAndStaleBudgetThenResumesAfterRefresh() throws InterruptedException {
        CapacityStore store = mock(CapacityStore.class);
        TestClock clock = new TestClock();
        CapacityManager manager = new CapacityManager(store, RateLimiterRegistry.ofDefaults(),
                2, "replica-a", clock);

        when(store.desiredTps()).thenReturn(0, 50, 50, 50);
        assertFalse(manager.acquirePermission());
        manager.refresh();
        assertFalse(manager.acquirePermission());
        manager.refresh();
        assertTrue(manager.acquirePermission());

        clock.advanceSeconds(31);
        assertFalse(manager.acquirePermission());
        assertFalse(manager.status().fresh());
        manager.refresh();
        assertTrue(manager.status().fresh());
        Thread.sleep(50);
        assertTrue(manager.acquirePermission());
    }

    private static final class TestClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        void advanceSeconds(long seconds) {
            now = now.plusSeconds(seconds);
        }

        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
