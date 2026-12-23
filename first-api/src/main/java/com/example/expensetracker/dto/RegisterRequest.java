package com.example.expensetracker.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.*;
import java.util.Locale;

@Schema(example = "{\"email\":\"person@example.invalid\",\"password\":\"example-password\",\"fullName\":\"Example User\"}")
public record RegisterRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(min = 12, max = 256) String password,
        @NotBlank @Size(max = 100) String fullName) {
    public RegisterRequest {
        if (email != null) email = email.strip().toLowerCase(Locale.ROOT);
        if (fullName != null) fullName = fullName.strip();
    }

    @Override
    public String toString() { return "RegisterRequest[credentials=<redacted>]"; }
}
