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
    @Mock com.example.expensetracker.repository.UserRepository users;
    @Mock BudgetSummaryCalculator calculator;
    @Mock BudgetAlertService alerts;
    @Mock User user;
    @Mock Category food;
    @Mock Category travel;
    @Mock Budget foodBudget;
    @InjectMocks BudgetService service;

    @Test
    void monthlySummaryDelegatesWithAuthenticatedUserAndRevision() {
        when(currentUser.get()).thenReturn(user);
        when(user.getId()).thenReturn(42L);
        when(users.findById(42L)).thenReturn(java.util.Optional.of(user));
        when(calculator.calculate(eq(42L), eq(java.time.YearMonth.of(2025, 12)), anyLong()))
                .thenReturn(new com.example.expensetracker.dto.BudgetSummaryResponse("2025-12", List.of()));
        assertEquals("2025-12", service.summary("2025-12").month());
        verify(calculator).calculate(42L, java.time.YearMonth.of(2025, 12), 0L);
    }

    @Test
    void invalidMonthFailsBeforeAccessingData() {
        assertThrows(InvalidRequestException.class, () -> service.summary("2025-13"));
        verifyNoInteractions(currentUser, budgets, expenses, categories, users, calculator, alerts);
    }
}
