package com.example.expensetracker.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableRabbit
@EnableScheduling
@EnableConfigurationProperties(NotificationProperties.class)
@ConditionalOnProperty(name = "app.notifications.transport", havingValue = "rabbit")
public class RabbitBudgetAlertConfig {
    public static final String EXCHANGE = "budget.alert.events";
    public static final String QUEUE = "budget.alert.q";
    public static final String DEAD_EXCHANGE = "budget.alert.dlx";
    public static final String DEAD_QUEUE = "budget.alert.dead";

    @Bean DirectExchange budgetAlertExchange() { return new DirectExchange(EXCHANGE, true, false); }
    @Bean DirectExchange budgetAlertDeadExchange() { return new DirectExchange(DEAD_EXCHANGE, true, false); }
    @Bean Queue budgetAlertQueue() {
        return QueueBuilder.durable(QUEUE).deadLetterExchange(DEAD_EXCHANGE).deadLetterRoutingKey(DEAD_QUEUE).build();
    }
    @Bean Queue budgetAlertDeadQueue() { return QueueBuilder.durable(DEAD_QUEUE).build(); }
    @Bean Binding budgetAlertBinding(Queue budgetAlertQueue, DirectExchange budgetAlertExchange) {
        return BindingBuilder.bind(budgetAlertQueue).to(budgetAlertExchange).with(QUEUE);
    }
    @Bean Binding budgetAlertDeadBinding(Queue budgetAlertDeadQueue, DirectExchange budgetAlertDeadExchange) {
        return BindingBuilder.bind(budgetAlertDeadQueue).to(budgetAlertDeadExchange).with(DEAD_QUEUE);
    }

    @Bean
    SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(ConnectionFactory connectionFactory) {
        var factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connectionFactory);
        factory.setDefaultRequeueRejected(false);
        return factory;
    }
}
