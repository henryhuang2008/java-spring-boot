package com.flashdeal.exception;

public class CacheUnavailableException extends RuntimeException {
    public CacheUnavailableException(Throwable cause) {
        super("Product details are temporarily unavailable.", cause);
    }
}
