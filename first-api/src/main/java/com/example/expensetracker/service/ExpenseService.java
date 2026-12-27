package com.example.expensetracker.service;

import com.example.expensetracker.dto.*;
import com.example.expensetracker.entity.*;
import com.example.expensetracker.exception.InvalidRequestException;
import com.example.expensetracker.exception.ResourceNotFoundException;
import com.example.expensetracker.repository.*;
import com.example.expensetracker.security.CurrentUser;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.time.LocalDate;
import java.time.YearMonth;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExpenseService {
    private final ExpenseRepository expenses;
    private final CategoryRepository categories;
    private final CurrentUser currentUser;
    private final UserRepository users;
    private final BudgetAlertService alerts;

    public ExpenseService(ExpenseRepository expenses, CategoryRepository categories, CurrentUser currentUser,
                          UserRepository users, BudgetAlertService alerts) {
        this.expenses = expenses;
        this.categories = categories;
        this.currentUser = currentUser;
        this.users = users;
        this.alerts = alerts;
    }

    @Transactional(readOnly = true)
    public PageResponse<ExpenseResponse> list(ExpenseFilter filter) {
        validateFilter(filter);
        Long userId = currentUser.get().getId();
        if (filter.categoryId() != null) {
            findCategory(filter.categoryId(), userId);
        }

        PageRequest page = PageRequest.of(filter.page(), filter.size(),
                Sort.by(Sort.Direction.DESC, "expenseDate", "id"));
        return PageResponse.from(expenses.findAll(scopedFilter(userId, filter), page)
                .map(ExpenseService::toResponse));
    }

    private static void validateFilter(ExpenseFilter filter) {
        if (filter.page() < 0 || filter.size() < 1 || filter.size() > 100
                || (long) filter.page() * filter.size() > Integer.MAX_VALUE) {
            throw new InvalidRequestException("Page must be nonnegative and size must be between 1 and 100, within the supported offset.");
        }
        if (filter.categoryId() != null && filter.categoryId() <= 0) {
            throw new InvalidRequestException("Category ID must be positive.");
        }
        if (filter.startDate() != null && filter.endDate() != null
                && filter.startDate().isAfter(filter.endDate())) {
            throw new InvalidRequestException("startDate must be on or before endDate.");
        }
    }

    private static Specification<Expense> scopedFilter(Long userId, ExpenseFilter filter) {
        return (root, query, builder) -> {
            var predicates = new ArrayList<Predicate>();
            predicates.add(builder.equal(root.get("user").get("id"), userId));
            if (filter.categoryId() != null) {
                predicates.add(builder.equal(root.get("category").get("id"), filter.categoryId()));
            }
            if (filter.startDate() != null) {
                predicates.add(builder.greaterThanOrEqualTo(root.<LocalDate>get("expenseDate"), filter.startDate()));
            }
            if (filter.endDate() != null) {
                predicates.add(builder.lessThanOrEqualTo(root.<LocalDate>get("expenseDate"), filter.endDate()));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }

    @Transactional(readOnly = true)
    public ExpenseResponse get(Long id) {
        return toResponse(findExpense(id, currentUser.get().getId()));
    }

    @Transactional
    public ExpenseResponse create(ExpenseRequest request) {
        User user = currentUser.get();
        alerts.lockOwner(user.getId());
        Category category = findCategory(request.categoryId(), user.getId());
        var saved = expenses.save(new Expense(request.amount(), request.description(), request.expenseDate(), category, user));
        expenses.flush();
        alerts.evaluate(user.getId(), category.getId(), category.getName(), YearMonth.from(request.expenseDate()));
        users.bumpSummaryRevision(user.getId());
        return toResponse(saved);
    }

    @Transactional
    public ExpenseResponse update(Long id, ExpenseRequest request) {
        Long userId = currentUser.get().getId();
        alerts.lockOwner(userId);
        Expense expense = findExpense(id, userId);
        Long previousCategoryId = expense.getCategory().getId();
        String previousCategoryName = expense.getCategory().getName();
        YearMonth previousMonth = YearMonth.from(expense.getExpenseDate());
        Category category = findCategory(request.categoryId(), userId);
        expense.update(request.amount(), request.description(), request.expenseDate(), category);
        expenses.flush();
        alerts.evaluate(userId, previousCategoryId, previousCategoryName, previousMonth);
        if (!previousCategoryId.equals(category.getId()) || !previousMonth.equals(YearMonth.from(request.expenseDate()))) {
            alerts.evaluate(userId, category.getId(), category.getName(), YearMonth.from(request.expenseDate()));
        }
        users.bumpSummaryRevision(userId);
        return toResponse(expense);
    }

    @Transactional
    public void delete(Long id) {
        Long userId = currentUser.get().getId();
        alerts.lockOwner(userId);
        Expense expense = findExpense(id, userId);
        Long categoryId = expense.getCategory().getId();
        String categoryName = expense.getCategory().getName();
        YearMonth month = YearMonth.from(expense.getExpenseDate());
        expenses.delete(expense);
        expenses.flush();
        alerts.evaluate(userId, categoryId, categoryName, month);
        users.bumpSummaryRevision(userId);
    }

    private Category findCategory(Long id, Long userId) {
        return categories.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found."));
    }

    private Expense findExpense(Long id, Long userId) {
        return expenses.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found."));
    }

    private static ExpenseResponse toResponse(Expense expense) {
        return new ExpenseResponse(expense.getId(), expense.getAmount(), expense.getDescription(),
                expense.getExpenseDate(), expense.getCategory().getId());
    }
}
