package com.example.orderintake;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.resilience4j.ratelimiter.RateLimiter;
import java.math.BigDecimal;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.kafka.support.Acknowledgment;

class OrderConsumerTest {
    @Mock
    private RateLimiter rateLimiter;

    @Mock
    private OrderStore orderStore;

    @Mock
    private Acknowledgment acknowledgment;

    private OrderConsumer consumer;
    private ConsumerRecord<String, OrderSubmission> record;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        consumer = new OrderConsumer(rateLimiter, orderStore);
        OrderSubmission submission = new OrderSubmission(UUID.randomUUID(), "customer", BigDecimal.ONE, "USD");
        record = new ConsumerRecord<>(OrderTopics.PRIMARY, 0, 0L, submission.orderId().toString(), submission);
    }

    @Test
    void defersWithoutWritingWhenCapacityIsExhausted() {
        when(rateLimiter.acquirePermission()).thenReturn(false);

        consumer.consume(record, acknowledgment);

        verify(acknowledgment).nack(any(java.time.Duration.class));
        verify(orderStore, never()).createOrVerify(any());
        verify(acknowledgment, never()).acknowledge();
    }

    @Test
    void acknowledgesAfterDatabaseSuccess() {
        when(rateLimiter.acquirePermission()).thenReturn(true);

        consumer.consume(record, acknowledgment);

        verify(orderStore).createOrVerify(record.value());
        verify(acknowledgment).acknowledge();
    }

    @Test
    void leavesFailureUnacknowledged() {
        when(rateLimiter.acquirePermission()).thenReturn(true);
        org.mockito.Mockito.doThrow(new IllegalStateException("database unavailable"))
                .when(orderStore).createOrVerify(any());

        assertThrows(IllegalStateException.class, () -> consumer.consume(record, acknowledgment));

        verify(acknowledgment, never()).acknowledge();
    }
}
