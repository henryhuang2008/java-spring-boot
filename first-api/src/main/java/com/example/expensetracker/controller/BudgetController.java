package com.example.expensetracker.controller;

import com.example.expensetracker.dto.*;
import com.example.expensetracker.service.BudgetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/budgets")
@Tag(name = "Budgets")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized")
public class BudgetController {
    private final BudgetService service;

    public BudgetController(BudgetService service) { this.service = service; }

    @PutMapping("/{month}/{categoryId}")
    @Operation(summary = "Set a monthly category budget", description = "Creates or replaces the single budget for an owned category and month.")
    @ApiResponse(responseCode = "201", description = "Budget created", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "200", description = "Budget replaced", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    @ApiResponse(responseCode = "409", ref = "#/components/responses/Conflict")
    public ResponseEntity<BudgetResponse> put(@Parameter(example = "2025-12") @PathVariable String month,
                                              @Parameter(example = "1") @PathVariable Long categoryId,
                                              @Valid @RequestBody BudgetRequest request) {
        var result = service.put(month, categoryId, request);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.budget());
    }

    @GetMapping("/summary")
    @Operation(summary = "Summarize monthly spending", description = "Shows spending, budget limits and remaining amount for every owned category; missing budgets have null limits.")
    @ApiResponse(responseCode = "200", description = "Monthly summary", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    public BudgetSummaryResponse summary(@Parameter(example = "2025-12") @RequestParam String month) {
        return service.summary(month);
    }
}
