package com.example.expensetracker.service;

import com.example.expensetracker.dto.SpendingTotal;
import com.example.expensetracker.entity.Budget;
import com.example.expensetracker.entity.Category;
import com.example.expensetracker.entity.User;
import com.example.expensetracker.exception.InvalidRequestException;
import com.example.expensetracker.repository.BudgetRepository;
import com.example.expensetracker.repository.CategoryRepository;
import com.example.expensetracker.repository.ExpenseRepository;
import com.example.expensetracker.security.CurrentUser;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BudgetServiceTest {
    @Mock BudgetRepository budgets;
    @Mock ExpenseRepository expenses;
    @Mock CategoryRepository categories;
    @Mock CurrentUser currentUser;
    @Mock User user;
    @Mock Category food;
    @Mock Category travel;
    @Mock Budget foodBudget;
    @InjectMocks BudgetService service;

    @Test
    void monthlySummaryCalculatesRemainingAndRepresentsMissingSpendingAndBudgets() {
        when(currentUser.get()).thenReturn(user);
        when(user.getId()).thenReturn(42L);
        when(food.getId()).thenReturn(1L);
        when(food.getName()).thenReturn("Food");
        when(travel.getId()).thenReturn(2L);
        when(travel.getName()).thenReturn("Travel");
        when(foodBudget.getCategory()).thenReturn(food);
        when(foodBudget.getLimitAmount()).thenReturn(new BigDecimal("20.00"));
        when(expenses.sumByCategory(42L, LocalDate.of(2025, 12, 1), LocalDate.of(2026, 1, 1)))
                .thenReturn(List.of(new SpendingTotal(1L, new BigDecimal("35.75"))));
        when(budgets.findAllByUserIdAndMonthYear(42L, "2025-12")).thenReturn(List.of(foodBudget));
        when(categories.findAllByUserIdOrderById(42L)).thenReturn(List.of(food, travel));

        var result = service.summary("2025-12").categories();

        assertEquals(new BigDecimal("-15.75"), result.get(0).remainingAmount());
        assertEquals(new BigDecimal("0.00"), result.get(1).spentAmount());
        assertNull(result.get(1).limitAmount());
        assertNull(result.get(1).remainingAmount());
        verify(expenses).sumByCategory(42L, LocalDate.of(2025, 12, 1), LocalDate.of(2026, 1, 1));
    }

    @Test
    void invalidMonthFailsBeforeAccessingData() {
        assertThrows(InvalidRequestException.class, () -> service.summary("2025-13"));
        verifyNoInteractions(currentUser, budgets, expenses, categories);
    }
}
