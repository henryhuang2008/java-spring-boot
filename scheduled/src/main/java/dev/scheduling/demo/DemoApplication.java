package dev.scheduling.demo;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;

@SpringBootApplication
public class DemoApplication {
    public static void main(String[] args) {
        SpringApplication.run(DemoApplication.class, args);
    }

    @Bean
    @Profile("spring-scheduled & xxl-job")
    static BeanFactoryPostProcessor rejectConflictingProfiles() {
        return beanFactory -> {
            throw new IllegalStateException("Activate only one scheduling profile: spring-scheduled or xxl-job.");
        };
    }
}
