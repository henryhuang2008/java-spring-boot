package com.example.expensetracker.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "budgets")
public class Budget {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(length = 7, nullable = false)
    private String monthYear;
    @Column(precision = 12, scale = 2, nullable = false)
    private BigDecimal limitAmount;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id")
    private Category category;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    protected Budget() {}

    public Budget(String monthYear, BigDecimal limitAmount, Category category, User user) {
        this.monthYear = monthYear;
        this.limitAmount = limitAmount;
        this.category = category;
        this.user = user;
    }

    public void replaceLimit(BigDecimal limitAmount) { this.limitAmount = limitAmount; }
    public Long getId() { return id; }
    public String getMonthYear() { return monthYear; }
    public BigDecimal getLimitAmount() { return limitAmount; }
    public Category getCategory() { return category; }
}
