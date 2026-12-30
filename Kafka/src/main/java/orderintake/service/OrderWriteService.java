package orderintake.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import orderintake.entity.OrderSubmission;
import orderintake.entity.OrderEntity;
import orderintake.exception.OrderSubmissionConflictException;
import orderintake.repository.OrderStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderWriteService {
    private final OrderStore orderStore;
    private final ObjectMapper objectMapper;

    public OrderWriteService(OrderStore orderStore, ObjectMapper objectMapper) {
        this.orderStore = orderStore;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void createOrVerify(OrderSubmission submission) {
        OrderEntity order = new OrderEntity(submission.orderId(), toJson(submission));
        if (!orderStore.insertIfAbsent(order) && !orderStore.payloadMatches(order)) {
            throw new OrderSubmissionConflictException(order.orderId());
        }
    }

    private String toJson(OrderSubmission submission) {
        try {
            return objectMapper.writeValueAsString(submission);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Order submission cannot be serialized", exception);
        }
    }
}
