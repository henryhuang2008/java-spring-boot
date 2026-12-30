package com.example.orderintake;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class OrderIntakeApplication {
    public static void main(String[] args) {
        SpringApplication.run(OrderIntakeApplication.class, args);
    }
}
