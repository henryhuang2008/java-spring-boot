package orderintake;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling  //turns on Spring's background task scheduler so beans annotated with @Scheduled actually run
public class OrderIntakeApplication {
    public static void main(String[] args) {
        SpringApplication.run(OrderIntakeApplication.class, args);
    }
}
