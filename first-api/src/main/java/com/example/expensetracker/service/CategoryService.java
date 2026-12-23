package com.example.expensetracker.service;

import com.example.expensetracker.dto.*;
import com.example.expensetracker.entity.Category;
import com.example.expensetracker.exception.*;
import com.example.expensetracker.repository.CategoryRepository;
import com.example.expensetracker.security.CurrentUser;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryService {
    private final CategoryRepository categories;
    private final CurrentUser currentUser;

    public CategoryService(CategoryRepository categories, CurrentUser currentUser) {
        this.categories = categories;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> list() {
        return categories.findAllByUserIdOrderById(currentUser.get().getId()).stream()
                .map(CategoryService::toResponse).toList();
    }

    @Transactional
    public CategoryResponse create(CategoryRequest request) {
        var user = currentUser.get();
        if (categories.existsByNameAndUserId(request.name(), user.getId())) {
            throw new ResourceConflictException("Category name already exists.");
        }
        return toResponse(categories.save(new Category(request.name(), user)));
    }

    @Transactional
    public void delete(Long id) {
        Category category = categories.findByIdAndUserId(id, currentUser.get().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found."));
        categories.delete(category);
        categories.flush();
    }

    private static CategoryResponse toResponse(Category category) {
        return new CategoryResponse(category.getId(), category.getName());
    }
}
