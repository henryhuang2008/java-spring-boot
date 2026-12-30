package orderintake.service;

import orderintake.component.OrderAdmission;
import orderintake.producer.OrderPublisher;
import orderintake.entity.OrderSubmission;
import orderintake.exception.OrderSubmissionConflictException;
import orderintake.entity.OrderTopics;
import orderintake.entity.RecoveryHeaders;
import orderintake.exception.ReplayAdmissionClosedException;
import orderintake.repository.ReplayAuditStore;
import orderintake.exception.ReplayIneligibleException;
import orderintake.exception.ReplayNotFoundException;


import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.stereotype.Service;

@Service
public class OrderReplayService {
    private static final String LEGACY_CONFLICT_REASON =
            "com.example.orderintake.OrderSubmissionConflictException:";
    private static final String PREVIOUS_CONFLICT_REASON =
            "orderintake.OrderSubmissionConflictException:";
    private final ConsumerFactory<String, OrderSubmission> consumerFactory;
    private final OrderPublisher publisher;
    private final ReplayAuditStore auditStore;
    private final OrderAdmission admission;
    private final CapacityManager capacityManager;

    public OrderReplayService(ConsumerFactory<String, OrderSubmission> consumerFactory,
            OrderPublisher publisher, ReplayAuditStore auditStore,
            OrderAdmission admission, CapacityManager capacityManager) {
        this.consumerFactory = consumerFactory;
        this.publisher = publisher;
        this.auditStore = auditStore;
        this.admission = admission;
        this.capacityManager = capacityManager;
    }

    public ReplayResult replay(int partition, long offset, String operator)
            throws InterruptedException, ExecutionException, TimeoutException {
        if (partition < 0 || offset < 0) {
            throw new IllegalArgumentException("Partition and offset must be nonnegative");
        }
        CapacityManager.BudgetStatus budget = capacityManager.status();
        if (!admission.isOpen() || !budget.fresh() || budget.desiredTps() == null
                || budget.desiredTps() == 0) {
            throw new ReplayAdmissionClosedException();
        }
        ConsumerRecord<String, OrderSubmission> record = findRecord(partition, offset);
        Header failureHeader = record.headers().lastHeader(RecoveryHeaders.FAILURE_REASON);
        if (failureHeader != null) {
            String reason = new String(failureHeader.value(), StandardCharsets.UTF_8);
            if (reason.startsWith(OrderSubmissionConflictException.class.getName() + ":")
                    || reason.startsWith(LEGACY_CONFLICT_REASON)
                    || reason.startsWith(PREVIOUS_CONFLICT_REASON)) {
                throw new ReplayIneligibleException();
            }
        }

        UUID orderId = record.value().orderId();
        long replayId = auditStore.requested(operator, partition, offset, orderId);
        publisher.publish(record.value());
        auditStore.published(replayId);
        return new ReplayResult(replayId, orderId);
    }

    private ConsumerRecord<String, OrderSubmission> findRecord(int partition, long offset) {
        TopicPartition topicPartition = new TopicPartition(OrderTopics.DLT, partition);
        try (Consumer<String, OrderSubmission> consumer = consumerFactory.createConsumer()) {
            consumer.assign(List.of(topicPartition));
            consumer.seek(topicPartition, offset);
            ConsumerRecords<String, OrderSubmission> records = consumer.poll(Duration.ofSeconds(5));
            for (ConsumerRecord<String, OrderSubmission> record : records.records(topicPartition)) {
                if (record.offset() == offset) {
                    return record;
                }
            }
        }
        throw new ReplayNotFoundException(partition, offset);
    }

    public record ReplayResult(long replayId, UUID orderId) {
    }
}
