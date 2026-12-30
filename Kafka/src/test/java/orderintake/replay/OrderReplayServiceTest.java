package orderintake.replay;

import orderintake.capacity.CapacityManager;
import orderintake.admission.OrderAdmission;
import orderintake.messaging.OrderPublisher;
import orderintake.OrderSubmission;
import orderintake.persistence.ReplayAuditStore;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.ConsumerFactory;
import orderintake.messaging.OrderTopics;
import orderintake.messaging.RecoveryHeaders;

class OrderReplayServiceTest {
    @Test
    void doesNotReadOrPublishWhenMaintenanceBudgetIsZero() {
        @SuppressWarnings("unchecked")
        ConsumerFactory<String, OrderSubmission> consumerFactory = mock(ConsumerFactory.class);
        OrderPublisher publisher = mock(OrderPublisher.class);
        ReplayAuditStore audit = mock(ReplayAuditStore.class);
        OrderAdmission admission = mock(OrderAdmission.class);
        CapacityManager capacity = mock(CapacityManager.class);
        when(admission.isOpen()).thenReturn(true);
        when(capacity.status()).thenReturn(new CapacityManager.BudgetStatus(
                "replica-a", 0, 0, 2, Instant.now(), true));
        OrderReplayService service = new OrderReplayService(
                consumerFactory, publisher, audit, admission, capacity);

        assertThrows(ReplayAdmissionClosedException.class,
                () -> service.replay(2, 0, "operator"));
        verifyNoInteractions(consumerFactory, publisher, audit);
    }

    @Test
    void rejectsConflictWrittenBeforePackageRename() {
        @SuppressWarnings("unchecked")
        ConsumerFactory<String, OrderSubmission> consumerFactory = mock(ConsumerFactory.class);
        @SuppressWarnings("unchecked")
        Consumer<String, OrderSubmission> consumer = mock(Consumer.class);
        OrderPublisher publisher = mock(OrderPublisher.class);
        ReplayAuditStore audit = mock(ReplayAuditStore.class);
        OrderAdmission admission = mock(OrderAdmission.class);
        CapacityManager capacity = mock(CapacityManager.class);
        when(admission.isOpen()).thenReturn(true);
        when(capacity.status()).thenReturn(new CapacityManager.BudgetStatus(
                "replica-a", 50, 25, 2, Instant.now(), true));
        when(consumerFactory.createConsumer()).thenReturn(consumer);
        TopicPartition location = new TopicPartition(OrderTopics.DLT, 1);
        OrderSubmission submission = new OrderSubmission(
                UUID.randomUUID(), "customer", BigDecimal.ONE, "USD");
        ConsumerRecord<String, OrderSubmission> record = new ConsumerRecord<>(
                OrderTopics.DLT, 1, 0L, submission.orderId().toString(), submission);
        record.headers().add(RecoveryHeaders.FAILURE_REASON,
                "com.example.orderintake.OrderSubmissionConflictException: conflict"
                        .getBytes(StandardCharsets.UTF_8));
        when(consumer.poll(any(Duration.class))).thenReturn(
                new ConsumerRecords<>(Map.of(location, List.of(record))));
        OrderReplayService service = new OrderReplayService(
                consumerFactory, publisher, audit, admission, capacity);

        assertThrows(ReplayIneligibleException.class, () -> service.replay(1, 0L, "operator"));
        verifyNoInteractions(publisher, audit);
    }
}
