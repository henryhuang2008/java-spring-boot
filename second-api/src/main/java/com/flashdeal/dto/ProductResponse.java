package com.flashdeal.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ProductResponse(Long id, String name, String description, BigDecimal originalPrice,
                              BigDecimal flashPrice, LocalDateTime startTime, LocalDateTime endTime) {
}
