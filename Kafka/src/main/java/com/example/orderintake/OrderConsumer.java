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
    private static final Duration CAPACITY_PAUSE = Duration.ofSeconds(1);

    private final RateLimiter writeRateLimiter;
    private final OrderStore orderStore;
    private final AtomicBoolean virtualThreadObserved = new AtomicBoolean();

    public OrderConsumer(RateLimiter writeRateLimiter, OrderStore orderStore) {
        this.writeRateLimiter = writeRateLimiter;
        this.orderStore = orderStore;
    }

    @KafkaListener(topics = OrderTopics.PRIMARY, groupId = "order-intake")
    public void consume(ConsumerRecord<String, OrderSubmission> record, Acknowledgment acknowledgment) {
        if (virtualThreadObserved.compareAndSet(false, true)) {
            logger.info("Order listener virtual thread: {}", Thread.currentThread().isVirtual());
        }
        if (!writeRateLimiter.acquirePermission()) {
            acknowledgment.nack(CAPACITY_PAUSE);
            return;
        }
        orderStore.createOrVerify(record.value());
        acknowledgment.acknowledge();
    }
}
