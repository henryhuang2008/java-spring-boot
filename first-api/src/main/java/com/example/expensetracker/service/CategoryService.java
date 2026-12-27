package com.example.expensetracker.service;

import com.example.expensetracker.dto.*;
import com.example.expensetracker.entity.Category;
import com.example.expensetracker.exception.*;
import com.example.expensetracker.repository.CategoryRepository;
import com.example.expensetracker.repository.UserRepository;
import com.example.expensetracker.security.CurrentUser;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryService {
    private final CategoryRepository categories;
    private final CurrentUser currentUser;
    private final UserRepository users;
    private final BudgetAlertService alerts;

    public CategoryService(CategoryRepository categories, CurrentUser currentUser, UserRepository users,
                           BudgetAlertService alerts) {
        this.categories = categories;
        this.currentUser = currentUser;
        this.users = users;
        this.alerts = alerts;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> list() {
        return categories.findAllByUserIdOrderById(currentUser.get().getId()).stream()
                .map(CategoryService::toResponse).toList();
    }

    @Transactional
    public CategoryResponse create(CategoryRequest request) {
        var user = currentUser.get();
        alerts.lockOwner(user.getId());
        if (categories.existsByNameAndUserId(request.name(), user.getId())) {
            throw new ResourceConflictException("Category name already exists.");
        }
        var saved = categories.save(new Category(request.name(), user));
        users.bumpSummaryRevision(user.getId());
        return toResponse(saved);
    }

    @Transactional
    public void delete(Long id) {
        Long userId = currentUser.get().getId();
        alerts.lockOwner(userId);
        Category category = categories.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found."));
        categories.delete(category);
        categories.flush();
        users.bumpSummaryRevision(userId);
    }

    private static CategoryResponse toResponse(Category category) {
        return new CategoryResponse(category.getId(), category.getName());
    }
}
