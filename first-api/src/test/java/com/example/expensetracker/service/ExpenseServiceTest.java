package com.example.expensetracker.service;

import com.example.expensetracker.dto.ExpenseFilter;
import com.example.expensetracker.dto.ExpenseRequest;
import com.example.expensetracker.entity.User;
import com.example.expensetracker.exception.InvalidRequestException;
import com.example.expensetracker.exception.ResourceNotFoundException;
import com.example.expensetracker.repository.CategoryRepository;
import com.example.expensetracker.repository.ExpenseRepository;
import com.example.expensetracker.security.CurrentUser;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExpenseServiceTest {
    @Mock ExpenseRepository expenses;
    @Mock CategoryRepository categories;
    @Mock CurrentUser currentUser;
    @Mock com.example.expensetracker.repository.UserRepository users;
    @Mock BudgetAlertService alerts;
    @Mock User user;
    @InjectMocks ExpenseService service;

    @Test
    void reversedDatesAreRejectedBeforeAnyQueries() {
        var filter = new ExpenseFilter(null, LocalDate.of(2025, 12, 31), LocalDate.of(2025, 12, 1), 0, 20);

        assertThrows(InvalidRequestException.class, () -> service.list(filter));
        verifyNoInteractions(currentUser, expenses, categories);
    }

    @Test
    void expenseCannotBeCreatedWithInaccessibleCategory() {
        when(currentUser.get()).thenReturn(user);
        when(user.getId()).thenReturn(42L);
        when(categories.findByIdAndUserId(7L, 42L)).thenReturn(Optional.empty());
        var request = new ExpenseRequest(new BigDecimal("10.00"), "Lunch", LocalDate.of(2025, 12, 1), 7L);

        assertThrows(ResourceNotFoundException.class, () -> service.create(request));
        verifyNoInteractions(expenses);
    }
}
