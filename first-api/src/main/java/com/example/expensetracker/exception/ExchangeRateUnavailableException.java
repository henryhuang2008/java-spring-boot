package com.example.expensetracker.exception;

public class ExchangeRateUnavailableException extends RuntimeException {
    public ExchangeRateUnavailableException() {
        super("Exchange rates are temporarily unavailable.");
    }
}
