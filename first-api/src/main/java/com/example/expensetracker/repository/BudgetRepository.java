package com.example.expensetracker.repository;

import com.example.expensetracker.entity.Budget;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BudgetRepository extends JpaRepository<Budget, Long> {
    Optional<Budget> findByUserIdAndCategoryIdAndMonthYear(Long userId, Long categoryId, String monthYear);

    @EntityGraph(attributePaths = "category")
    List<Budget> findAllByUserIdAndMonthYear(Long userId, String monthYear);
}
