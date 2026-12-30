package orderintake.producer;

import orderintake.entity.OrderSubmission;
import orderintake.entity.OrderTopics;


import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

@Service
public class OrderPublisher {
    private final KafkaTemplate<String, OrderSubmission> kafkaTemplate;
    private final Duration confirmationTimeout;

    public OrderPublisher(KafkaTemplate<String, OrderSubmission> kafkaTemplate,
            @Value("${orders.producer.confirmation-timeout}") Duration confirmationTimeout) {
        this.kafkaTemplate = kafkaTemplate;
        this.confirmationTimeout = confirmationTimeout;
    }

    public void publish(OrderSubmission submission) throws InterruptedException, ExecutionException, TimeoutException {
        kafkaTemplate.send(OrderTopics.PRIMARY, submission.orderId().toString(), submission)
                .get(confirmationTimeout.toMillis(), TimeUnit.MILLISECONDS);
    }
}
