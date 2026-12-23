package com.example.expensetracker.service;

import com.example.expensetracker.dto.*;
import com.example.expensetracker.entity.Budget;
import com.example.expensetracker.exception.InvalidRequestException;
import com.example.expensetracker.exception.ResourceNotFoundException;
import com.example.expensetracker.repository.*;
import com.example.expensetracker.security.CurrentUser;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BudgetService {
    private final BudgetRepository budgets;
    private final ExpenseRepository expenses;
    private final CategoryRepository categories;
    private final CurrentUser currentUser;

    public BudgetService(BudgetRepository budgets, ExpenseRepository expenses,
                         CategoryRepository categories, CurrentUser currentUser) {
        this.budgets = budgets;
        this.expenses = expenses;
        this.categories = categories;
        this.currentUser = currentUser;
    }

    @Transactional
    public BudgetWriteResult put(String month, Long categoryId, BudgetRequest request) {
        YearMonth parsedMonth = parseMonth(month);
        if (categoryId <= 0) {
            throw new InvalidRequestException("Category ID must be positive.");
        }

        var user = currentUser.get();
        var category = categories.findOwnedForUpdate(categoryId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found."));
        String monthYear = parsedMonth.toString();
        var existing = budgets.findByUserIdAndCategoryIdAndMonthYear(user.getId(), categoryId, monthYear);

        if (existing.isPresent()) {
            Budget budget = existing.get();
            budget.replaceLimit(request.limitAmount());
            return new BudgetWriteResult(toResponse(budget), false);
        }

        Budget budget = budgets.save(new Budget(monthYear, request.limitAmount(), category, user));
        return new BudgetWriteResult(toResponse(budget), true);
    }

    @Transactional(readOnly = true)
    public BudgetSummaryResponse summary(String month) {
        YearMonth parsedMonth = parseMonth(month);
        Long userId = currentUser.get().getId();
        Map<Long, BigDecimal> spending = expenses.sumByCategory(userId, parsedMonth.atDay(1),
                parsedMonth.plusMonths(1).atDay(1)).stream()
                .collect(Collectors.toMap(SpendingTotal::categoryId, SpendingTotal::amount));
        Map<Long, BigDecimal> limits = budgets.findAllByUserIdAndMonthYear(userId, parsedMonth.toString()).stream()
                .collect(Collectors.toMap(budget -> budget.getCategory().getId(), Budget::getLimitAmount));

        var summaries = categories.findAllByUserIdOrderById(userId).stream().map(category -> {
            BigDecimal spent = spending.getOrDefault(category.getId(), BigDecimal.ZERO.setScale(2));
            BigDecimal limit = limits.get(category.getId());
            BigDecimal remaining = limit == null ? null : limit.subtract(spent);
            return new CategoryBudgetSummary(category.getId(), category.getName(), spent, limit, remaining);
        }).toList();

        return new BudgetSummaryResponse(parsedMonth.toString(), summaries);
    }

    private static YearMonth parseMonth(String month) {
        if (month == null || !month.matches("[0-9]{4}-(0[1-9]|1[0-2])") || month.startsWith("0000")) {
            throw new InvalidRequestException("Month must use YYYY-MM with a year from 0001 to 9999.");
        }
        return YearMonth.parse(month);
    }

    private static BudgetResponse toResponse(Budget budget) {
        return new BudgetResponse(budget.getId(), budget.getMonthYear(), budget.getCategory().getId(),
                budget.getLimitAmount());
    }
}
