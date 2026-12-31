package com.example.multitenantaop.order;

import com.example.multitenantaop.api.ResourceConflictException;
import com.example.multitenantaop.api.ResourceNotFoundException;
import com.example.multitenantaop.inventory.InventoryRepository;
import com.example.multitenantaop.audit.AuditedAction;
import com.example.multitenantaop.lock.DistributedLock;
import com.example.multitenantaop.tenancy.TenantRoute;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {
    private final OrderRepository orders;
    private final InventoryRepository inventory;

    public OrderService(OrderRepository orders, InventoryRepository inventory) {
        this.orders = orders;
        this.inventory = inventory;
    }

    @TenantRoute
    @Transactional
    public OrderResponse create(CreateOrderRequest request, String actor) {
        if (!inventory.existsById(request.productId())) {
            throw new ResourceNotFoundException("Product inventory was not found");
        }
        return OrderResponse.from(orders.save(new Order(request.productId(), request.quantity(), actor)));
    }

    @TenantRoute
    @Transactional(readOnly = true)
    public OrderResponse get(Long id) {
        return OrderResponse.from(orders.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order was not found")));
    }

    @TenantRoute
    @DistributedLock(key = "'order:' + #orderId")
    @Transactional
    @AuditedAction(action = "ORDER_RESERVED")
    public ReservationResult reserve(Long orderId) {
        Order order = orders.findLockedById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order was not found"));
        if (order.getStatus() == Order.Status.RESERVED) {
            return new ReservationResult(OrderResponse.from(order), false);
        }
        int updated = inventory.reserve(order.getProductId(), order.getQuantity());
        if (updated != 1) {
            throw new ResourceConflictException("Insufficient available stock");
        }
        order.reserve();
        return new ReservationResult(OrderResponse.from(order), true);
    }
}
