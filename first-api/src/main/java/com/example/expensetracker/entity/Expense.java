package com.example.expensetracker.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "expenses")
public class Expense {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(precision = 12, scale = 2)
    private BigDecimal amount;
    private String description;
    private LocalDate expenseDate;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id")
    private Category category;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    protected Expense() {}

    public Expense(BigDecimal amount, String description, LocalDate expenseDate, Category category, User user) {
        this.user = user;
        update(amount, description, expenseDate, category);
    }

    public void update(BigDecimal amount, String description, LocalDate expenseDate, Category category) {
        this.amount = amount;
        this.description = description;
        this.expenseDate = expenseDate;
        this.category = category;
    }

    public Long getId() { return id; }
    public BigDecimal getAmount() { return amount; }
    public String getDescription() { return description; }
    public LocalDate getExpenseDate() { return expenseDate; }
    public Category getCategory() { return category; }
}
