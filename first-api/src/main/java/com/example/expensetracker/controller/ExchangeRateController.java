package com.example.expensetracker.controller;

import com.example.expensetracker.dto.ExchangeRateResponse;
import com.example.expensetracker.service.ExchangeRateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/exchange-rates")
@Tag(name = "Exchange rates")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized")
public class ExchangeRateController {
    private final ExchangeRateService service;

    public ExchangeRateController(ExchangeRateService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Get the latest available exchange rate")
    @ApiResponse(responseCode = "200", description = "Exchange rate", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "502", description = "Exchange rate provider unavailable")
    public ExchangeRateResponse latest(@Parameter(example = "USD") @RequestParam String base,
                                       @Parameter(example = "EUR") @RequestParam String target) {
        return service.latest(base, target);
    }
}
