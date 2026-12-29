package com.example.orderintake;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.kafka.KafkaException;

class OrderConsumerTest {
    @Mock
    private RateLimiter rateLimiter;

    @Mock
    private OrderStore orderStore;

    @Mock
    private OrderRecovery orderRecovery;

    @Mock
    private Acknowledgment acknowledgment;

    private OrderConsumer consumer;
    private ConsumerRecord<String, OrderSubmission> record;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        RateLimiterConfig rateLimiterConfig = RateLimiterConfig.custom()
                .limitForPeriod(1)
                .limitRefreshPeriod(Duration.ofMillis(40))
                .timeoutDuration(Duration.ZERO)
                .build();
        when(rateLimiter.getRateLimiterConfig()).thenReturn(rateLimiterConfig);
        consumer = new OrderConsumer(rateLimiter, orderStore, orderRecovery);
        OrderSubmission submission = new OrderSubmission(UUID.randomUUID(), "customer", BigDecimal.ONE, "USD");
        record = new ConsumerRecord<>(OrderTopics.PRIMARY, 0, 0L, submission.orderId().toString(), submission);
        when(orderRecovery.timeUntilEligible(record)).thenReturn(Duration.ZERO);
    }

    @Test
    void defersWithoutWritingWhenCapacityIsExhausted() {
        when(rateLimiter.acquirePermission()).thenReturn(false);

        consumer.consumePrimary(record, acknowledgment);

        verify(acknowledgment).nack(any(java.time.Duration.class));
        verify(orderStore, never()).createOrVerify(any());
        verify(acknowledgment, never()).acknowledge();
    }

    @Test
    void acknowledgesAfterDatabaseSuccess() {
        when(rateLimiter.acquirePermission()).thenReturn(true);

        consumer.consumePrimary(record, acknowledgment);

        verify(orderStore).createOrVerify(record.value());
        verify(acknowledgment).acknowledge();
    }

    @Test
    void leavesFailureUnacknowledged() {
        when(rateLimiter.acquirePermission()).thenReturn(true);
        org.mockito.Mockito.doThrow(new IllegalStateException("database unavailable"))
                .when(orderStore).createOrVerify(any());

        assertThrows(IllegalStateException.class, () -> consumer.consumePrimary(record, acknowledgment));

        verify(acknowledgment, never()).acknowledge();
    }

    @Test
    void waitsForRetryDueTimeWithoutTakingCapacity() {
        when(orderRecovery.timeUntilEligible(record)).thenReturn(Duration.ofSeconds(2));

        consumer.consumeRetry(record, acknowledgment);

        verify(acknowledgment).nack(Duration.ofSeconds(2));
        verify(rateLimiter, never()).acquirePermission();
        verifyNoInteractions(orderStore);
    }

    @Test
    void acknowledgesAfterConfirmedRetryPublication() {
        when(rateLimiter.acquirePermission()).thenReturn(true);
        TransientDataAccessResourceException failure =
                new TransientDataAccessResourceException("database unavailable");
        org.mockito.Mockito.doThrow(failure).when(orderStore).createOrVerify(record.value());

        consumer.consumePrimary(record, acknowledgment);

        verify(orderRecovery).publishRetryOrDeadLetter(record, failure);
        verify(acknowledgment).acknowledge();
    }

    @Test
    void retryCapacityWaitDoesNotForwardOrWrite() {
        ConsumerRecord<String, OrderSubmission> retryRecord =
                new ConsumerRecord<>(OrderTopics.RETRY_0, 0, 1L, record.key(), record.value());
        retryRecord.headers().add(RecoveryHeaders.FAILURE_ATTEMPTS, "1".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        retryRecord.headers().add(RecoveryHeaders.FIRST_RETRYABLE_FAILURE_AT,
                "2026-01-01T00:00:00Z".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        when(orderRecovery.timeUntilEligible(retryRecord)).thenReturn(Duration.ZERO);
        when(rateLimiter.acquirePermission()).thenReturn(false);

        consumer.consumeRetry(retryRecord, acknowledgment);

        verify(acknowledgment).nack(Duration.ofMillis(40));
        verify(orderStore, never()).createOrVerify(any());
        verify(orderRecovery, never()).publishRetryOrDeadLetter(any(), any());
        verify(acknowledgment, never()).acknowledge();
        org.junit.jupiter.api.Assertions.assertEquals("1", new String(
                retryRecord.headers().lastHeader(RecoveryHeaders.FAILURE_ATTEMPTS).value(),
                java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void failedRecoveryPublishLeavesSourceUnacknowledged() {
        when(rateLimiter.acquirePermission()).thenReturn(true);
        TransientDataAccessResourceException failure =
                new TransientDataAccessResourceException("database unavailable");
        org.mockito.Mockito.doThrow(failure).when(orderStore).createOrVerify(record.value());
        org.mockito.Mockito.doThrow(new KafkaException("forward failed"))
                .when(orderRecovery).publishRetryOrDeadLetter(record, failure);

        assertThrows(KafkaException.class, () -> consumer.consumePrimary(record, acknowledgment));

        verify(acknowledgment, never()).acknowledge();
    }

    @Test
    void successfulDelayedAttemptIsAcknowledgedAfterTheDeadline() {
        ConsumerRecord<String, OrderSubmission> retryRecord =
                new ConsumerRecord<>(OrderTopics.RETRY_2, 0, 4L, record.key(), record.value());
        retryRecord.headers().add(RecoveryHeaders.FIRST_RETRYABLE_FAILURE_AT,
                "2026-01-01T00:00:00Z".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        when(orderRecovery.timeUntilEligible(retryRecord)).thenReturn(Duration.ZERO);
        when(rateLimiter.acquirePermission()).thenReturn(true);

        consumer.consumeRetry(retryRecord, acknowledgment);

        verify(orderStore).createOrVerify(retryRecord.value());
        verify(acknowledgment).acknowledge();
        verify(orderRecovery, never()).publishDeadLetter(any(), any());
    }
}
