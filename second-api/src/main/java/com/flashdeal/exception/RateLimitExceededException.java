package com.flashdeal.exception;

public class RateLimitExceededException extends RuntimeException {
    public RateLimitExceededException() {
        super("Too many flash-sale attempts.");
    }
}
