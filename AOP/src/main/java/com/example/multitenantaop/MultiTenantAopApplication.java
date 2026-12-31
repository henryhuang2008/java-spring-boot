package com.example.multitenantaop;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class MultiTenantAopApplication {
    public static void main(String[] args) {
        SpringApplication.run(MultiTenantAopApplication.class, args);
    }
}
