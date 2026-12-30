package orderintake.service;

import orderintake.entity.OrderSubmission;
import orderintake.entity.OrderTopics;
import orderintake.entity.RecoveryHeaders;


import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

@Service
public class OrderRecovery {
    private final KafkaTemplate<String, OrderSubmission> kafkaTemplate;
    private final Duration confirmationTimeout;
    private final Duration recoveryWindow;
    private final Clock clock;
    private final Counter dltPublished;

    @Autowired
    public OrderRecovery(KafkaTemplate<String, OrderSubmission> kafkaTemplate,
            @Value("${orders.producer.confirmation-timeout}") Duration confirmationTimeout,
            @Value("${orders.retry.window:1h}") Duration recoveryWindow,
            MeterRegistry meterRegistry) {
        this(kafkaTemplate, confirmationTimeout, recoveryWindow, Clock.systemUTC(), meterRegistry);
    }

    OrderRecovery(KafkaTemplate<String, OrderSubmission> kafkaTemplate,
            Duration confirmationTimeout, Duration recoveryWindow, Clock clock) {
        this(kafkaTemplate, confirmationTimeout, recoveryWindow, clock, new SimpleMeterRegistry());
    }

    OrderRecovery(KafkaTemplate<String, OrderSubmission> kafkaTemplate,
            Duration confirmationTimeout, Duration recoveryWindow, Clock clock, MeterRegistry meterRegistry) {
        if (recoveryWindow.isNegative() || recoveryWindow.isZero()) {
            throw new IllegalArgumentException("The recovery window must be positive");
        }
        this.kafkaTemplate = kafkaTemplate;
        this.confirmationTimeout = confirmationTimeout;
        this.recoveryWindow = recoveryWindow;
        this.clock = clock;
        this.dltPublished = meterRegistry.counter("orders.dlt.published");
    }

    public Duration timeUntilEligible(ConsumerRecord<String, OrderSubmission> record) {
        Instant nextEligibleAt = readInstant(record, RecoveryHeaders.NEXT_ELIGIBLE_ATTEMPT_AT);
        if (nextEligibleAt == null || !nextEligibleAt.isAfter(clock.instant())) {
            return Duration.ZERO;
        }
        return Duration.between(clock.instant(), nextEligibleAt);
    }

    public void publishRetryOrDeadLetter(ConsumerRecord<String, OrderSubmission> record, Exception failure) {
        Instant failedAt = clock.instant();
        Instant firstFailureAt = readInstant(record, RecoveryHeaders.FIRST_RETRYABLE_FAILURE_AT);
        if (firstFailureAt == null) {
            firstFailureAt = failedAt;
        }
        int attempts = readInt(record, RecoveryHeaders.FAILURE_ATTEMPTS, 0) + 1;
        Instant deadline = firstFailureAt.plus(recoveryWindow);
        if (!failedAt.isBefore(deadline)) {
            publish(record, OrderTopics.DLT, firstFailureAt, null, attempts, failure);
            return;
        }
        Duration delay = retryDelay(attempts);
        Instant nextEligibleAt = failedAt.plus(delay);
        if (nextEligibleAt.isAfter(deadline)) {
            nextEligibleAt = deadline;
        }
        String retryTopic = OrderTopics.RETRY_PREFIX + Math.min(attempts - 1, 2);
        publish(record, retryTopic, firstFailureAt, nextEligibleAt, attempts, failure);
    }

    public void publishDeadLetter(ConsumerRecord<String, OrderSubmission> record, Exception failure) {
        publish(record, OrderTopics.DLT,
                readInstant(record, RecoveryHeaders.FIRST_RETRYABLE_FAILURE_AT),
                null, readInt(record, RecoveryHeaders.FAILURE_ATTEMPTS, 0), failure);
    }

    private Duration retryDelay(int attempts) {
        long seconds = 2L << Math.min(attempts - 1, 8);
        return Duration.ofSeconds(Math.min(seconds, 300));
    }

    private void publish(ConsumerRecord<String, OrderSubmission> source, String destination,
            Instant firstFailureAt, Instant nextEligibleAt, int attempts, Exception failure) {
        RecordHeaders headers = new RecordHeaders();
        put(headers, RecoveryHeaders.ORIGINAL_TOPIC,
                readString(source, RecoveryHeaders.ORIGINAL_TOPIC, source.topic()));
        put(headers, RecoveryHeaders.ORIGINAL_PARTITION,
                readString(source, RecoveryHeaders.ORIGINAL_PARTITION, Integer.toString(source.partition())));
        put(headers, RecoveryHeaders.ORIGINAL_OFFSET,
                readString(source, RecoveryHeaders.ORIGINAL_OFFSET, Long.toString(source.offset())));
        if (firstFailureAt != null) {
            put(headers, RecoveryHeaders.FIRST_RETRYABLE_FAILURE_AT, firstFailureAt.toString());
        }
        if (nextEligibleAt != null) {
            put(headers, RecoveryHeaders.NEXT_ELIGIBLE_ATTEMPT_AT, nextEligibleAt.toString());
        }
        put(headers, RecoveryHeaders.FAILURE_ATTEMPTS, Integer.toString(attempts));
        put(headers, RecoveryHeaders.FAILURE_REASON, failure.getClass().getName() + ": " + failure.getMessage());

        ProducerRecord<String, OrderSubmission> forwarded = new ProducerRecord<>(
                destination, source.partition(), source.key(), source.value(), headers);
        try {
            kafkaTemplate.send(forwarded).get(confirmationTimeout.toMillis(), TimeUnit.MILLISECONDS);
            if (destination.equals(OrderTopics.DLT)) {
                dltPublished.increment();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new KafkaException("Kafka recovery publication was interrupted", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new KafkaException("Kafka recovery publication was not confirmed", exception);
        }
    }

    private Instant readInstant(ConsumerRecord<?, ?> record, String name) {
        String value = readString(record, name, null);
        return value == null ? null : Instant.parse(value);
    }

    private int readInt(ConsumerRecord<?, ?> record, String name, int fallback) {
        String value = readString(record, name, null);
        return value == null ? fallback : Integer.parseInt(value);
    }

    private String readString(ConsumerRecord<?, ?> record, String name, String fallback) {
        Header header = record.headers().lastHeader(name);
        return header == null ? fallback : new String(header.value(), StandardCharsets.UTF_8);
    }

    private void put(RecordHeaders headers, String name, String value) {
        headers.add(name, value.getBytes(StandardCharsets.UTF_8));
    }
}
