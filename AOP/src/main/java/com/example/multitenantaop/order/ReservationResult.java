package com.example.multitenantaop.order;

public record ReservationResult(OrderResponse order, boolean newlyReserved) {}
