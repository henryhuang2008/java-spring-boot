package com.example.expensetracker.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(example = "{\"id\":1,\"name\":\"Food\"}")
public record CategoryResponse(Long id, String name) {}
