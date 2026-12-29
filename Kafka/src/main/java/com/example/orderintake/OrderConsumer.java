package com.example.orderintake;

import io.github.resilience4j.ratelimiter.RateLimiter;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

@Component
public class OrderConsumer {
    private static final Logger logger = LoggerFactory.getLogger(OrderConsumer.class);
    private final RateLimiter writeRateLimiter;
    private final Duration capacityPause;
    private final OrderStore orderStore;
    private final OrderRecovery orderRecovery;
    private final AtomicBoolean primaryVirtualThreadObserved = new AtomicBoolean();
    private final AtomicBoolean retryVirtualThreadObserved = new AtomicBoolean();

    public OrderConsumer(RateLimiter writeRateLimiter, OrderStore orderStore, OrderRecovery orderRecovery) {
        this.writeRateLimiter = writeRateLimiter;
        this.capacityPause = writeRateLimiter.getRateLimiterConfig().getLimitRefreshPeriod();
        this.orderStore = orderStore;
        this.orderRecovery = orderRecovery;
    }

    @KafkaListener(topics = OrderTopics.PRIMARY, groupId = "order-intake", concurrency = "2")
    public void consumePrimary(ConsumerRecord<String, OrderSubmission> record, Acknowledgment acknowledgment) {
        if (primaryVirtualThreadObserved.compareAndSet(false, true)) {
            logger.info("Primary order listener virtual thread: {}", Thread.currentThread().isVirtual());
        }
        consume(record, acknowledgment);
    }

    @KafkaListener(topics = {OrderTopics.RETRY_0, OrderTopics.RETRY_1, OrderTopics.RETRY_2},
            groupId = "order-intake-retry", concurrency = "3")
    public void consumeRetry(ConsumerRecord<String, OrderSubmission> record, Acknowledgment acknowledgment) {
        if (retryVirtualThreadObserved.compareAndSet(false, true)) {
            logger.info("Retry order listener virtual thread: {}", Thread.currentThread().isVirtual());
        }
        consume(record, acknowledgment);
    }

    private void consume(ConsumerRecord<String, OrderSubmission> record, Acknowledgment acknowledgment) {
        Duration untilEligible = orderRecovery.timeUntilEligible(record);
        if (!untilEligible.isZero()) {
            acknowledgment.nack(untilEligible);
            return;
        }
        if (!writeRateLimiter.acquirePermission()) {
            acknowledgment.nack(capacityPause);
            return;
        }
        try {
            orderStore.createOrVerify(record.value());
        } catch (OrderSubmissionConflictException exception) {
            orderRecovery.publishDeadLetter(record, exception);
        } catch (org.springframework.dao.DataAccessException exception) {
            orderRecovery.publishRetryOrDeadLetter(record, exception);
        } catch (org.springframework.transaction.TransactionException exception) {
            orderRecovery.publishRetryOrDeadLetter(record, exception);
        }
        acknowledgment.acknowledge();
    }
}
