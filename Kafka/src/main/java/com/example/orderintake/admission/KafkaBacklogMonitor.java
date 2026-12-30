package com.example.orderintake.admission;

import com.example.orderintake.OrderSubmission;
import com.example.orderintake.messaging.OrderTopics;
import com.example.orderintake.messaging.RecoveryHeaders;

import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class KafkaBacklogMonitor {
    private static final Logger logger = LoggerFactory.getLogger(KafkaBacklogMonitor.class);
    private static final Duration STALE_AFTER = Duration.ofSeconds(30);
    private static final List<String> RETRY_TOPICS = List.of(
            OrderTopics.RETRY_0, OrderTopics.RETRY_1, OrderTopics.RETRY_2);

    private final AdminClient adminClient;
    private final ConsumerFactory<String, OrderSubmission> consumerFactory;
    private final long maxPrimaryLag;
    private final long maxRetryLag;
    private final long maxDltRecords;
    private final Duration maxPendingAge;
    private final Clock clock;
    private final AtomicReference<Snapshot> latest = new AtomicReference<>();

    @Autowired
    public KafkaBacklogMonitor(KafkaAdmin kafkaAdmin,
            ConsumerFactory<String, OrderSubmission> consumerFactory,
            @Value("${orders.admission.max-primary-lag:100000}") long maxPrimaryLag,
            @Value("${orders.admission.max-retry-lag:100000}") long maxRetryLag,
            @Value("${orders.admission.max-dlt-records:1000000}") long maxDltRecords,
            @Value("${orders.admission.max-pending-age:30m}") Duration maxPendingAge) {
        this(AdminClient.create(kafkaAdmin.getConfigurationProperties()), consumerFactory,
                maxPrimaryLag, maxRetryLag, maxDltRecords, maxPendingAge, Clock.systemUTC());
    }

    KafkaBacklogMonitor(AdminClient adminClient,
            ConsumerFactory<String, OrderSubmission> consumerFactory,
            long maxPrimaryLag, long maxRetryLag, long maxDltRecords,
            Duration maxPendingAge, Clock clock) {
        if (maxPrimaryLag < 1 || maxRetryLag < 1 || maxDltRecords < 1
                || maxPendingAge.isNegative() || maxPendingAge.isZero()) {
            throw new IllegalArgumentException("Admission thresholds must be positive");
        }
        this.adminClient = adminClient;
        this.consumerFactory = consumerFactory;
        this.maxPrimaryLag = maxPrimaryLag;
        this.maxRetryLag = maxRetryLag;
        this.maxDltRecords = maxDltRecords;
        this.maxPendingAge = maxPendingAge;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        refresh();
    }

    @Scheduled(fixedDelayString = "${orders.admission.refresh-interval-ms:5000}")
    public void scheduledRefresh() {
        try {
            refresh();
        } catch (Exception exception) {
            logger.warn("Kafka backlog refresh failed. Admission closes when measurements become stale.", exception);
        }
    }

    public void refresh() {
        try {
            List<String> topics = List.of(OrderTopics.PRIMARY,
                    OrderTopics.RETRY_0, OrderTopics.RETRY_1, OrderTopics.RETRY_2, OrderTopics.DLT);
            var descriptions = adminClient.describeTopics(topics).allTopicNames().get(5, TimeUnit.SECONDS);
            Map<TopicPartition, OffsetSpec> earliestRequest = new HashMap<>();
            Map<TopicPartition, OffsetSpec> latestRequest = new HashMap<>();
            for (String topic : topics) {
                descriptions.get(topic).partitions().forEach(partition -> {
                    TopicPartition key = new TopicPartition(topic, partition.partition());
                    earliestRequest.put(key, OffsetSpec.earliest());
                    latestRequest.put(key, OffsetSpec.latest());
                });
            }
            var earliest = adminClient.listOffsets(earliestRequest).all().get(5, TimeUnit.SECONDS);
            var latestOffsets = adminClient.listOffsets(latestRequest).all().get(5, TimeUnit.SECONDS);
            Map<TopicPartition, OffsetAndMetadata> primaryCommitted = committed("order-intake");
            Map<TopicPartition, OffsetAndMetadata> retryCommitted = committed("order-intake-retry");
            long primaryLag = 0;
            long retryLag = 0;
            long dltCount = 0;
            Map<TopicPartition, Long> pending = new HashMap<>();
            for (TopicPartition partition : latestRequest.keySet()) {
                long start = earliest.get(partition).offset();
                long end = latestOffsets.get(partition).offset();
                if (partition.topic().equals(OrderTopics.DLT)) {
                    dltCount += end - start;
                    continue;
                }
                Map<TopicPartition, OffsetAndMetadata> positions =
                        partition.topic().equals(OrderTopics.PRIMARY) ? primaryCommitted : retryCommitted;
                long committedOffset = positions.containsKey(partition)
                        ? Math.max(start, positions.get(partition).offset()) : start;
                long lag = Math.max(0, end - committedOffset);
                if (partition.topic().equals(OrderTopics.PRIMARY)) {
                    primaryLag += lag;
                } else if (RETRY_TOPICS.contains(partition.topic())) {
                    retryLag += lag;
                }
                if (lag > 0) {
                    pending.put(partition, committedOffset);
                }
            }

            Duration oldestAge = oldestPendingAge(pending);
            latest.set(new Snapshot(primaryLag, retryLag, dltCount, oldestAge, clock.instant()));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Kafka backlog refresh was interrupted", exception);
        } catch (ExecutionException | java.util.concurrent.TimeoutException exception) {
            throw new IllegalStateException("Kafka backlog refresh failed", exception);
        }
    }

    private Map<TopicPartition, OffsetAndMetadata> committed(String groupId)
            throws InterruptedException, ExecutionException, java.util.concurrent.TimeoutException {
        try {
            return adminClient.listConsumerGroupOffsets(groupId)
                    .partitionsToOffsetAndMetadata().get(5, TimeUnit.SECONDS);
        } catch (ExecutionException exception) {
            if (exception.getCause() instanceof GroupIdNotFoundException) {
                return Map.of();
            }
            throw exception;
        }
    }

    private Duration oldestPendingAge(Map<TopicPartition, Long> pending) {
        if (pending.isEmpty()) {
            return Duration.ZERO;
        }
        try (Consumer<String, OrderSubmission> consumer = consumerFactory.createConsumer()) {
            consumer.assign(List.copyOf(pending.keySet()));
            pending.forEach(consumer::seek);
            Instant oldest = clock.instant();
            Map<TopicPartition, Long> remaining = new HashMap<>(pending);
            long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
            while (!remaining.isEmpty() && System.nanoTime() < deadline) {
                ConsumerRecords<String, OrderSubmission> records = consumer.poll(Duration.ofMillis(500));
                for (TopicPartition partition : List.copyOf(remaining.keySet())) {
                    for (ConsumerRecord<String, OrderSubmission> record : records.records(partition)) {
                        if (record.offset() == remaining.get(partition)) {
                            remaining.remove(partition);
                            if (record.timestamp() > 0) {
                                Instant timestamp = Instant.ofEpochMilli(record.timestamp());
                                if (timestamp.isBefore(oldest)) {
                                    oldest = timestamp;
                                }
                            }
                            var firstFailure = record.headers()
                                    .lastHeader(RecoveryHeaders.FIRST_RETRYABLE_FAILURE_AT);
                            if (firstFailure != null) {
                                Instant failureTime = Instant.parse(new String(
                                        firstFailure.value(), StandardCharsets.UTF_8));
                                if (failureTime.isBefore(oldest)) {
                                    oldest = failureTime;
                                }
                            }
                            break;
                        }
                    }
                }
            }
            if (!remaining.isEmpty()) {
                throw new IllegalStateException("Could not read oldest pending records on " + remaining.keySet());
            }
            return Duration.between(oldest, clock.instant());
        }
    }

    public boolean allowsAdmission() {
        Snapshot snapshot = latest.get();
        return snapshot != null
                && Duration.between(snapshot.observedAt(), clock.instant()).compareTo(STALE_AFTER) <= 0
                && snapshot.primaryLag() < maxPrimaryLag
                && snapshot.retryLag() < maxRetryLag
                && snapshot.dltCount() < maxDltRecords
                && snapshot.oldestPendingAge().compareTo(maxPendingAge) < 0;
    }

    public Snapshot snapshot() {
        return latest.get();
    }

    @PreDestroy
    public void close() {
        adminClient.close();
    }

    public record Snapshot(long primaryLag, long retryLag, long dltCount,
            Duration oldestPendingAge, Instant observedAt) {
    }
}
