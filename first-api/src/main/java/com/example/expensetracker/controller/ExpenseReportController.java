package com.example.expensetracker.controller;

import com.example.expensetracker.dto.ExpenseBreakdownResponse;
import com.example.expensetracker.service.ExpenseReportService;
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
@RequestMapping("/api/reports")
@Tag(name = "Reports")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized")
public class ExpenseReportController {
    private final ExpenseReportService service;

    public ExpenseReportController(ExpenseReportService service) {
        this.service = service;
    }

    @GetMapping("/expense-breakdown")
    @Operation(summary = "Get monthly expense totals by category")
    @ApiResponse(responseCode = "200", description = "Expense breakdown", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    public ExpenseBreakdownResponse breakdown(@Parameter(example = "2026-12") @RequestParam String month) {
        return service.breakdown(month);
    }
}
