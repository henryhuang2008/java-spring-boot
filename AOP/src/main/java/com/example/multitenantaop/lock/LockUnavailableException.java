package com.example.multitenantaop.lock;

public class LockUnavailableException extends RuntimeException {
    public LockUnavailableException(String message, Throwable cause) { super(message, cause); }
}
