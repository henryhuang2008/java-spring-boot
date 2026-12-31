package com.example.multitenantaop.audit;

import java.util.List;
import com.example.multitenantaop.api.ResourceNotFoundException;
import com.example.multitenantaop.order.OrderRepository;
import com.example.multitenantaop.tenancy.TenantRoute;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {
    private final AuditEventRepository events;
    private final OrderRepository orders;

    public AuditService(AuditEventRepository events, OrderRepository orders) {
        this.events = events;
        this.orders = orders;
    }

    @TenantRoute
    @Transactional(readOnly = true)
    public List<AuditEventResponse> forOrder(Long orderId) {
        if (!orders.existsById(orderId)) {
            throw new ResourceNotFoundException("Order was not found");
        }
        return events.findByOrderIdOrderByOccurredAtAsc(orderId).stream()
                .map(AuditEventResponse::from).toList();
    }
}
