package com.example.orderintake.replay;

import com.example.orderintake.capacity.CapacityManager;
import com.example.orderintake.admission.OrderAdmission;
import com.example.orderintake.messaging.OrderPublisher;
import com.example.orderintake.OrderSubmission;
import com.example.orderintake.persistence.ReplayAuditStore;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.ConsumerFactory;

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
}
