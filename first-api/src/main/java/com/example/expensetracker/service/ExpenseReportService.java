package com.example.expensetracker.service;

import com.example.expensetracker.dto.CategoryExpenseTotal;
import com.example.expensetracker.dto.ExpenseBreakdownResponse;
import com.example.expensetracker.exception.InvalidRequestException;
import com.example.expensetracker.repository.ExpenseReportJdbcRepository;
import com.example.expensetracker.security.CurrentUser;
import java.math.BigDecimal;
import java.time.YearMonth;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExpenseReportService {
    private final ExpenseReportJdbcRepository reports;
    private final CurrentUser currentUser;

    public ExpenseReportService(ExpenseReportJdbcRepository reports, CurrentUser currentUser) {
        this.reports = reports;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public ExpenseBreakdownResponse breakdown(String month) {
        if (month == null || !month.matches("[0-9]{4}-(0[1-9]|1[0-2])") || month.startsWith("0000")) {
            throw new InvalidRequestException("Month must use YYYY-MM with a year from 0001 to 9999.");
        }
        YearMonth parsedMonth = YearMonth.parse(month);
        var categories = reports.categoryTotals(currentUser.get().getId(), parsedMonth.atDay(1),
                parsedMonth.plusMonths(1).atDay(1));
        BigDecimal total = categories.stream().map(CategoryExpenseTotal::amount)
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        return new ExpenseBreakdownResponse(parsedMonth.toString(), total, categories);
    }
}
