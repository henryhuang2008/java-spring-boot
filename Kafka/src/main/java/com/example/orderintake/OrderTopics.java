package com.example.orderintake;

public final class OrderTopics {
    public static final String PRIMARY = "orders-topic";
    public static final String DLT = "orders-topic-dlt";
    public static final String RETRY_PREFIX = "orders-topic-retry-";

    private OrderTopics() {
    }
}
