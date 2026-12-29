package com.flashdeal.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record SeckillRequest(@NotNull @Positive Long productId) {
}
