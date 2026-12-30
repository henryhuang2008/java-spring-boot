package orderintake;

import java.util.Map;
import orderintake.component.KafkaBacklogMonitor;
import orderintake.component.OperatorAuthFilter;
import orderintake.component.OrderAdmission;
import orderintake.component.OrderMetrics;
import orderintake.config.OrderCapacityConfiguration;
import orderintake.config.OrderListenerConfiguration;
import orderintake.consumer.OrderConsumer;
import orderintake.controller.OperatorController;
import orderintake.producer.OrderPublisher;
import orderintake.repository.CapacityStore;
import orderintake.repository.OrderStore;
import orderintake.repository.ReplayAuditStore;
import orderintake.service.CapacityManager;
import orderintake.service.OrderRecovery;
import orderintake.service.OrderReplayService;
import orderintake.service.OrderWriteService;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = "orderintake.worker")
@Import({OrderConsumer.class, OrderWriteService.class, OrderStore.class,
        CapacityManager.class, CapacityStore.class, OrderCapacityConfiguration.class,
        OrderListenerConfiguration.class, OrderRecovery.class, OrderReplayService.class,
        ReplayAuditStore.class, OrderPublisher.class, OperatorController.class,
        OperatorAuthFilter.class, KafkaBacklogMonitor.class, OrderAdmission.class, OrderMetrics.class})
@EnableScheduling
public class OrderConsumerApplication {
    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(OrderConsumerApplication.class);
        application.setDefaultProperties(Map.of("server.port", "8081"));
        application.run(args);
    }
}
