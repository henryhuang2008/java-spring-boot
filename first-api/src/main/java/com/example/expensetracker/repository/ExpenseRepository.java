package com.example.expensetracker.repository;

import com.example.expensetracker.entity.Expense;
import com.example.expensetracker.dto.SpendingTotal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExpenseRepository extends JpaRepository<Expense, Long>, JpaSpecificationExecutor<Expense> {
    @Override
    @EntityGraph(attributePaths = "category")
    Page<Expense> findAll(Specification<Expense> specification, Pageable pageable);

    @EntityGraph(attributePaths = "category")
    Optional<Expense> findByIdAndUserId(Long id, Long userId);

    @Query("""
            select new com.example.expensetracker.dto.SpendingTotal(e.category.id, sum(e.amount))
            from Expense e
            where e.user.id = :userId and e.expenseDate >= :start and e.expenseDate < :end
            group by e.category.id
            """)
    List<SpendingTotal> sumByCategory(@Param("userId") Long userId, @Param("start") LocalDate start,
                                     @Param("end") LocalDate end);
}
