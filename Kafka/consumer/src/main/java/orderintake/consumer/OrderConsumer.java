package orderintake.consumer;

import orderintake.service.CapacityManager;
import orderintake.service.OrderRecovery;
import orderintake.service.OrderWriteService;
import orderintake.entity.OrderSubmission;
import orderintake.exception.OrderSubmissionConflictException;
import orderintake.entity.OrderTopics;


import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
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
    private final CapacityManager capacityManager;
    private final OrderWriteService orderWriteService;
    private final OrderRecovery orderRecovery;
    private final Counter writeAttempts;
    private final AtomicBoolean primaryVirtualThreadObserved = new AtomicBoolean();
    private final AtomicBoolean retryVirtualThreadObserved = new AtomicBoolean();

    public OrderConsumer(CapacityManager capacityManager, OrderWriteService orderWriteService,
            OrderRecovery orderRecovery,
            MeterRegistry meterRegistry) {
        this.capacityManager = capacityManager;
        this.orderWriteService = orderWriteService;
        this.orderRecovery = orderRecovery;
        this.writeAttempts = meterRegistry.counter("orders.write.attempts");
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
        if (!capacityManager.acquirePermission()) {
            acknowledgment.nack(capacityManager.capacityPause());
            return;
        }
        try {
            writeAttempts.increment();
            orderWriteService.createOrVerify(record.value());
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
