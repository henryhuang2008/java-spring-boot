package com.example.expensetracker.service;

import com.example.expensetracker.dto.CategoryRequest;
import com.example.expensetracker.entity.User;
import com.example.expensetracker.exception.ResourceConflictException;
import com.example.expensetracker.repository.CategoryRepository;
import com.example.expensetracker.security.CurrentUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {
    @Mock CategoryRepository categories;
    @Mock CurrentUser currentUser;
    @Mock com.example.expensetracker.repository.UserRepository users;
    @Mock BudgetAlertService alerts;
    @Mock User user;
    @InjectMocks CategoryService service;

    @Test
    void duplicateNameIsRejectedBeforeSaving() {
        when(currentUser.get()).thenReturn(user);
        when(user.getId()).thenReturn(42L);
        when(categories.existsByNameAndUserId("Food", 42L)).thenReturn(true);

        assertThrows(ResourceConflictException.class, () -> service.create(new CategoryRequest("Food")));
        verify(categories, never()).save(any());
    }
}
