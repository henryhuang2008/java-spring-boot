package com.example.orderintake;

import java.util.UUID;

public class OrderSubmissionConflictException extends RuntimeException {
    public OrderSubmissionConflictException(UUID orderId) {
        super("Order submission conflicts with the committed order " + orderId);
    }
}
