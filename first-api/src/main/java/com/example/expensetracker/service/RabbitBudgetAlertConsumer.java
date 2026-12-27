package com.example.expensetracker.service;

import com.example.expensetracker.config.RabbitBudgetAlertConfig;
import com.example.expensetracker.config.NotificationProperties;
import com.example.expensetracker.repository.BudgetAlertEventRepository;
import java.util.UUID;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.notifications.transport", havingValue = "rabbit")
public class RabbitBudgetAlertConsumer {
    private final BudgetAlertEventRepository events;
    private final NotificationWriter writer;
    private final NotificationProperties properties;

    public RabbitBudgetAlertConsumer(BudgetAlertEventRepository events, NotificationWriter writer,
                                     NotificationProperties properties) {
        this.events = events;
        this.writer = writer;
        this.properties = properties;
    }

    @RabbitListener(queues = RabbitBudgetAlertConfig.QUEUE)
    public void onMessage(String eventId) {
        for (int attempt = 1; attempt <= properties.retryAttempts(); attempt++) {
            try {
                var event = events.find(UUID.fromString(eventId))
                        .orElseThrow(() -> new IllegalStateException("Budget alert event not found."));
                writer.store(event);
                return;
            } catch (RuntimeException exception) {
                if (attempt == properties.retryAttempts()) {
                    throw new AmqpRejectAndDontRequeueException("Budget alert delivery failed for event " + eventId, exception);
                }
                try {
                    Thread.sleep(properties.retryDelay().toMillis() * attempt);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new AmqpRejectAndDontRequeueException("Budget alert delivery interrupted for event " + eventId, interrupted);
                }
            }
        }
    }
}
