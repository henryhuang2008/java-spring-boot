package com.example.expensetracker.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.*;
import java.util.Locale;

@Schema(example = "{\"email\":\"person@example.invalid\",\"password\":\"example-password\"}")
public record LoginRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(max = 256) String password) {
    public LoginRequest {
        if (email != null) email = email.strip().toLowerCase(Locale.ROOT);
    }

    @Override
    public String toString() { return "LoginRequest[credentials=<redacted>]"; }
}
