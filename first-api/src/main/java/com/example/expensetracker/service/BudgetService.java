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
    private final UserRepository users;
    private final BudgetSummaryCalculator calculator;

    public BudgetService(BudgetRepository budgets, ExpenseRepository expenses,
                         CategoryRepository categories, CurrentUser currentUser, UserRepository users,
                         BudgetSummaryCalculator calculator) {
        this.budgets = budgets;
        this.expenses = expenses;
        this.categories = categories;
        this.currentUser = currentUser;
        this.users = users;
        this.calculator = calculator;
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
            users.bumpSummaryRevision(user.getId());
            return new BudgetWriteResult(toResponse(budget), false);
        }

        Budget budget = budgets.save(new Budget(monthYear, request.limitAmount(), category, user));
        users.bumpSummaryRevision(user.getId());
        return new BudgetWriteResult(toResponse(budget), true);
    }

    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public BudgetSummaryResponse summary(String month) {
        YearMonth parsedMonth = parseMonth(month);
        Long userId = currentUser.get().getId();
        long revision = users.findById(userId).orElseThrow().getSummaryRevision();
        return calculator.calculate(userId, parsedMonth, revision);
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
