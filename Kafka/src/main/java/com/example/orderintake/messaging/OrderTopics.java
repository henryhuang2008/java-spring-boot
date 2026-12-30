package com.example.orderintake.messaging;

public final class OrderTopics {
    public static final String PRIMARY = "orders-topic";
    public static final String DLT = "orders-topic-dlt";
    public static final String RETRY_PREFIX = "orders-topic-retry-";
    public static final String RETRY_0 = RETRY_PREFIX + "0";
    public static final String RETRY_1 = RETRY_PREFIX + "1";
    public static final String RETRY_2 = RETRY_PREFIX + "2";

    private OrderTopics() {
    }
}
