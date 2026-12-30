package orderintake;

import orderintake.component.KafkaBacklogMonitor;
import orderintake.component.OperatorAuthFilter;
import orderintake.component.OrderAdmission;
import orderintake.controller.OrderController;
import orderintake.producer.OrderPublisher;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = "orderintake.api")
@Import({OrderController.class, OrderPublisher.class, OrderAdmission.class,
        KafkaBacklogMonitor.class, OperatorAuthFilter.class})
@EnableScheduling
public class OrderApiApplication {
    public static void main(String[] args) {
        SpringApplication.run(OrderApiApplication.class, args);
    }
}
