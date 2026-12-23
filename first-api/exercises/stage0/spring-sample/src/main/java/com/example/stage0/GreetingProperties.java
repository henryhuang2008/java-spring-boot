package com.example.stage0;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "demo")
public record GreetingProperties(String message) {}
