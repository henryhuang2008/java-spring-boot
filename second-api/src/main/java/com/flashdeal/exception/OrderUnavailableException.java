package com.flashdeal.exception;

public class OrderUnavailableException extends RuntimeException {
    public OrderUnavailableException(String message) {
        super(message);
    }

    public OrderUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
