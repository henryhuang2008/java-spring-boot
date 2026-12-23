package com.example.expensetracker.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.api-docs")
public record ApiDocumentationProperties(boolean enabled) {}
