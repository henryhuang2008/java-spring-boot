package com.example.orderintake.messaging;

public final class RecoveryHeaders {
    public static final String FIRST_RETRYABLE_FAILURE_AT = "orders-first-retryable-failure-at";
    public static final String NEXT_ELIGIBLE_ATTEMPT_AT = "orders-next-eligible-attempt-at";
    public static final String ORIGINAL_TOPIC = "orders-original-topic";
    public static final String ORIGINAL_PARTITION = "orders-original-partition";
    public static final String ORIGINAL_OFFSET = "orders-original-offset";
    public static final String FAILURE_REASON = "orders-failure-reason";
    public static final String FAILURE_ATTEMPTS = "orders-failure-attempts";

    private RecoveryHeaders() {
    }
}
