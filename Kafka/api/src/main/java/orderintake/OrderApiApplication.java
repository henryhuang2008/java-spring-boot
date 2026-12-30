package orderintake;

import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import orderintake.component.KafkaBacklogMonitor;
import orderintake.component.OperatorAuthFilter;
import orderintake.component.OrderAdmission;
import orderintake.controller.OrderController;
import orderintake.controller.OperatorController;
import orderintake.repository.CapacityStore;
import orderintake.repository.ReplayAuditStore;
import orderintake.service.CapacityManager;
import orderintake.service.OrderReplayService;
import orderintake.producer.OrderPublisher;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = "orderintake.api")
@Import({OrderController.class, OrderPublisher.class, OrderAdmission.class,
        KafkaBacklogMonitor.class, OperatorAuthFilter.class, OperatorController.class,
        CapacityStore.class, ReplayAuditStore.class, OrderReplayService.class})
@EnableScheduling
public class OrderApiApplication {
    @Bean
    public CapacityManager apiCapacityManager(CapacityStore store,
            @Value("${orders.capacity.max-replicas}") int maxReplicas,
            @Value("${orders.instance-id}") String instanceId) {
        return new CapacityManager(store, RateLimiterRegistry.ofDefaults(), maxReplicas, instanceId, false);
    }

    public static void main(String[] args) {
        SpringApplication.run(OrderApiApplication.class, args);
    }
}
