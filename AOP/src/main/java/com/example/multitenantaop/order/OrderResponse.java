package com.example.multitenantaop.order;

public record OrderResponse(Long id, Long productId, int quantity, Order.Status status) {
    public static OrderResponse from(Order order) {
        return new OrderResponse(order.getId(), order.getProductId(), order.getQuantity(), order.getStatus());
    }
}
