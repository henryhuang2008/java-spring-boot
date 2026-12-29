package com.example.orderintake;

import java.time.Instant;

public record RecoveryMetadata(
        String originalTopic,
        int originalPartition,
        long originalOffset,
        Instant firstRetryableFailureAt,
        Instant nextEligibleAttemptAt,
        String failureReason) {
}
