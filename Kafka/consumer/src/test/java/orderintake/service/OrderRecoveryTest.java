package orderintake.service;

import orderintake.entity.OrderSubmission;
import orderintake.exception.OrderSubmissionConflictException;
import orderintake.entity.OrderTopics;
import orderintake.entity.RecoveryHeaders;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.apache.kafka.common.record.TimestampType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;

class OrderRecoveryTest {
    private static final Instant FIRST_FAILURE = Instant.parse("2026-01-01T00:00:00Z");

    @Mock
    private KafkaTemplate<String, OrderSubmission> kafkaTemplate;

    private ConsumerRecord<String, OrderSubmission> source;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        OrderSubmission submission = new OrderSubmission(UUID.randomUUID(), "customer", BigDecimal.ONE, "USD");
        source = new ConsumerRecord<>(OrderTopics.PRIMARY, 1, 7, submission.orderId().toString(), submission);
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.completedFuture(null));
    }

    @Test
    void firstFailureStartsWindowFromDatabaseFailure() {
        at(FIRST_FAILURE).publishRetryOrDeadLetter(source, databaseFailure());

        ProducerRecord<String, OrderSubmission> forwarded = sentRecord();
        assertEquals("orders-topic-retry-0", forwarded.topic());
        assertEquals(1, forwarded.partition());
        assertEquals("7", header(forwarded, RecoveryHeaders.ORIGINAL_OFFSET));
        assertEquals(FIRST_FAILURE.toString(), header(forwarded, RecoveryHeaders.FIRST_RETRYABLE_FAILURE_AT));
        assertEquals(FIRST_FAILURE.plusSeconds(2).toString(), header(forwarded, RecoveryHeaders.NEXT_ELIGIBLE_ATTEMPT_AT));
    }

    @Test
    void deadlineIsEvaluatedAfterAnActualFailure() {
        source.headers().add(RecoveryHeaders.FIRST_RETRYABLE_FAILURE_AT,
                FIRST_FAILURE.toString().getBytes(StandardCharsets.UTF_8));
        source.headers().add(RecoveryHeaders.FAILURE_ATTEMPTS, "4".getBytes(StandardCharsets.UTF_8));

        at(FIRST_FAILURE.plus(Duration.ofHours(1))).publishRetryOrDeadLetter(source, databaseFailure());

        assertEquals(OrderTopics.DLT, sentRecord().topic());
        assertEquals("5", header(sentRecord(), RecoveryHeaders.FAILURE_ATTEMPTS));
    }

    @Test
    void conflictGoesDirectlyToDeadLetterTopic() {
        at(FIRST_FAILURE).publishDeadLetter(source,
                new OrderSubmissionConflictException(source.value().orderId()));

        assertEquals(OrderTopics.DLT, sentRecord().topic());
        assertEquals("0", header(sentRecord(), RecoveryHeaders.FAILURE_ATTEMPTS));
    }

    @Test
    void failedForwardLeavesSourceForRedelivery() {
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker unavailable")));

        assertThrows(KafkaException.class,
                () -> at(FIRST_FAILURE).publishRetryOrDeadLetter(source, databaseFailure()));
    }

    @Test
    void oldPrimaryRecordGetsAFullWindowFromItsFirstDatabaseFailure() {
        OrderSubmission submission = source.value();
        ConsumerRecord<String, OrderSubmission> oldRecord = new ConsumerRecord<>(
                OrderTopics.PRIMARY, 1, 7, FIRST_FAILURE.minus(Duration.ofDays(2)).toEpochMilli(),
                TimestampType.CREATE_TIME, null, 0, 0, source.key(), submission, new RecordHeaders());

        at(FIRST_FAILURE).publishRetryOrDeadLetter(oldRecord, databaseFailure());

        assertEquals(OrderTopics.RETRY_0, sentRecord().topic());
        assertEquals(FIRST_FAILURE.toString(),
                header(sentRecord(), RecoveryHeaders.FIRST_RETRYABLE_FAILURE_AT));
    }

    @Test
    void nextRetryIsClampedToDeadline() {
        source.headers().add(RecoveryHeaders.FIRST_RETRYABLE_FAILURE_AT,
                FIRST_FAILURE.toString().getBytes(StandardCharsets.UTF_8));
        source.headers().add(RecoveryHeaders.FAILURE_ATTEMPTS, "8".getBytes(StandardCharsets.UTF_8));

        at(FIRST_FAILURE.plus(Duration.ofMinutes(58))).publishRetryOrDeadLetter(source, databaseFailure());

        assertEquals(FIRST_FAILURE.plus(Duration.ofHours(1)).toString(),
                header(sentRecord(), RecoveryHeaders.NEXT_ELIGIBLE_ATTEMPT_AT));
    }

    @Test
    void deadLetterPublishFailureLeavesTheSourceForRedelivery() {
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker unavailable")));

        assertThrows(KafkaException.class, () -> at(FIRST_FAILURE).publishDeadLetter(source,
                new OrderSubmissionConflictException(source.value().orderId())));
    }

    @Test
    void unconfirmedFirstForwardCanStartANewWindowOnRedelivery() {
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker unavailable")));
        assertThrows(KafkaException.class,
                () -> at(FIRST_FAILURE).publishRetryOrDeadLetter(source, databaseFailure()));

        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.completedFuture(null));
        Instant afterRedelivery = FIRST_FAILURE.plusSeconds(30);
        at(afterRedelivery).publishRetryOrDeadLetter(source, databaseFailure());

        ArgumentCaptor<ProducerRecord> captor = ArgumentCaptor.forClass(ProducerRecord.class);
        org.mockito.Mockito.verify(kafkaTemplate, org.mockito.Mockito.times(2)).send(captor.capture());
        assertEquals(afterRedelivery.toString(),
                header(captor.getAllValues().get(1), RecoveryHeaders.FIRST_RETRYABLE_FAILURE_AT));
    }

    private OrderRecovery at(Instant time) {
        return new OrderRecovery(kafkaTemplate, Duration.ofSeconds(5), Duration.ofHours(1),
                Clock.fixed(time, ZoneOffset.UTC));
    }

    private TransientDataAccessResourceException databaseFailure() {
        return new TransientDataAccessResourceException("database unavailable");
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private ProducerRecord<String, OrderSubmission> sentRecord() {
        ArgumentCaptor<ProducerRecord> captor = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafkaTemplate).send(captor.capture());
        return captor.getValue();
    }

    private String header(ProducerRecord<?, ?> record, String name) {
        return new String(record.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }
}
