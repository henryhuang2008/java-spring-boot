package com.example.expensetracker.service;

import com.example.expensetracker.repository.BudgetAlertEventRepository;
import com.example.expensetracker.repository.BudgetRepository;
import com.example.expensetracker.repository.BudgetAlertQueryRepository;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

@Service
public class BudgetAlertService {
    private final BudgetAlertQueryRepository queries;
    private final BudgetRepository budgets;
    private final BudgetAlertEventRepository events;
    private final ApplicationEventPublisher publisher;

    public BudgetAlertService(BudgetAlertQueryRepository queries, BudgetRepository budgets,
                              BudgetAlertEventRepository events, ApplicationEventPublisher publisher) {
        this.queries = queries;
        this.budgets = budgets;
        this.events = events;
        this.publisher = publisher;
    }

    public void lockOwner(long userId) {
        queries.lockOwner(userId);
    }

    public void evaluate(long userId, long categoryId, String categoryName, YearMonth month) {
        var budget = budgets.findByUserIdAndCategoryIdAndMonthYear(userId, categoryId, month.toString());
        if (budget.isEmpty()) { return; }
        BigDecimal spent = queries.spending(userId, categoryId, month);
        BigDecimal limit = budget.get().getLimitAmount();
        if (!BudgetAlertPolicy.qualifies(spent, limit)) { return; }
        var event = new BudgetAlertEvent(UUID.randomUUID(), userId, categoryId, categoryName,
                month.toString(), spent, limit, Instant.now());
        if (events.insert(event)) { publisher.publishEvent(event); }
    }
}
