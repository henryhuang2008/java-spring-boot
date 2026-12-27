package com.example.expensetracker.service;

import com.example.expensetracker.config.RabbitBudgetAlertConfig;
import com.example.expensetracker.repository.BudgetAlertEventRepository;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(name = "app.notifications.transport", havingValue = "rabbit")
public class RabbitBudgetAlertPublisher {
    private static final Logger logger = LoggerFactory.getLogger(RabbitBudgetAlertPublisher.class);
    private final BudgetAlertEventRepository events;
    private final RabbitTemplate rabbit;

    public RabbitBudgetAlertPublisher(BudgetAlertEventRepository events, RabbitTemplate rabbit) {
        this.events = events;
        this.rabbit = rabbit;
    }

    @Scheduled(fixedDelayString = "${app.notifications.poll-delay:2000}")
    @Transactional
    public void publishPending() {
        var ids = events.due();
        for (UUID id : ids) {
            try {
                rabbit.invoke(operations -> {
                    operations.convertAndSend(RabbitBudgetAlertConfig.EXCHANGE,
                            RabbitBudgetAlertConfig.QUEUE, id.toString());
                    operations.waitForConfirmsOrDie(5000);
                    return null;
                });
                events.markPublished(id);
            } catch (RuntimeException exception) {
                events.markFailed(id);
                logger.warn("Budget alert publish retry scheduled for event {}", id);
            }
        }
    }
}
