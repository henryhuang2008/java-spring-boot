package com.example.expensetracker.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import org.springframework.data.domain.Page;

@Schema(example = "{\"content\":[{\"id\":42,\"amount\":12.40,\"description\":\"Lunch\",\"expenseDate\":\"2025-12-22\",\"categoryId\":1}],\"page\":0,\"size\":20,\"totalElements\":1,\"totalPages\":1}")
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    public static <T> PageResponse<T> from(Page<T> result) {
        return new PageResponse<>(result.getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }
}
