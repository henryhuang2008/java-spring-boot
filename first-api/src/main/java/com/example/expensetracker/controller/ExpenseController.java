package com.example.expensetracker.controller;

import com.example.expensetracker.dto.*;
import com.example.expensetracker.service.ExpenseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/expenses")
@Tag(name = "Expenses")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized")
public class ExpenseController {
    private final ExpenseService service;

    public ExpenseController(ExpenseService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "Filter and page expenses",
            description = "Both date bounds are inclusive. Results sort by expense date descending, then ID descending.")
    @ApiResponse(responseCode = "200", description = "Expense page", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    public PageResponse<ExpenseResponse> list(
            @Parameter(description = "Owned category ID", example = "1") @RequestParam(required = false) Long categoryId,
            @Parameter(example = "2025-12-01") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(example = "2025-12-31") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @Parameter(description = "Zero-based page index", example = "0") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size, between 1 and 100", example = "20") @RequestParam(defaultValue = "20") int size) {
        return service.list(new ExpenseFilter(categoryId, startDate, endDate, page, size));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get an owned expense")
    @ApiResponse(responseCode = "200", description = "Expense details", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    public ExpenseResponse get(@PathVariable Long id) { return service.get(id); }

    @PostMapping
    @Operation(summary = "Create an expense")
    @ApiResponse(responseCode = "201", description = "Expense created", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    @ApiResponse(responseCode = "409", ref = "#/components/responses/Conflict")
    public ResponseEntity<ExpenseResponse> create(@Valid @RequestBody ExpenseRequest request) {
        var expense = service.create(request);
        return ResponseEntity.created(URI.create("/api/expenses/" + expense.id())).body(expense);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace an expense", description = "All four request fields are required.")
    @ApiResponse(responseCode = "200", description = "Expense replaced", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    @ApiResponse(responseCode = "409", ref = "#/components/responses/Conflict")
    public ExpenseResponse update(@PathVariable Long id, @Valid @RequestBody ExpenseRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an expense")
    @ApiResponse(responseCode = "204", description = "Expense deleted", content = @Content)
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
