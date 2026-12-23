package com.example.expensetracker.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(example = "{\"id\":1,\"email\":\"person@example.invalid\",\"fullName\":\"Example User\"}")
public record RegisterResponse(Long id, String email, String fullName) {}
