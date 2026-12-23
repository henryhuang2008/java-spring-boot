package com.example.expensetracker.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(example = "{\"name\":\"Food\"}")
public record CategoryRequest(@NotBlank @Size(max = 100) String name) {}
