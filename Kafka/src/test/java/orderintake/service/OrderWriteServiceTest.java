package orderintake.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.UUID;
import orderintake.entity.OrderSubmission;
import orderintake.entity.OrderEntity;
import orderintake.exception.OrderSubmissionConflictException;
import orderintake.repository.OrderStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

class OrderWriteServiceTest {
    @Mock
    private OrderStore orderStore;

    private OrderWriteService service;
    private OrderSubmission submission;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        service = new OrderWriteService(orderStore, new ObjectMapper());
        submission = new OrderSubmission(UUID.randomUUID(), "customer", new BigDecimal("12.50"), "USD");
    }

    @Test
    void insertsTheOriginalOrderPayload() throws Exception {
        when(orderStore.insertIfAbsent(any())).thenReturn(true);

        service.createOrVerify(submission);

        ArgumentCaptor<OrderEntity> order = ArgumentCaptor.forClass(OrderEntity.class);
        verify(orderStore).insertIfAbsent(order.capture());
        verify(orderStore, never()).payloadMatches(any());
        org.junit.jupiter.api.Assertions.assertEquals(submission.orderId(), order.getValue().orderId());
        org.junit.jupiter.api.Assertions.assertEquals("customer",
                new ObjectMapper().readTree(order.getValue().payloadJson()).get("customerId").asText());
    }

    @Test
    void matchingExistingOrderSucceeds() {
        when(orderStore.payloadMatches(any())).thenReturn(true);

        assertDoesNotThrow(() -> service.createOrVerify(submission));
    }

    @Test
    void conflictingExistingOrderFails() {
        assertThrows(OrderSubmissionConflictException.class,
                () -> service.createOrVerify(submission));
    }
}
