package com.example.expensetracker.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ExchangeRateResponse(String base, String target, LocalDate date, BigDecimal rate) {}
