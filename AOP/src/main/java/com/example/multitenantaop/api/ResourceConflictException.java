package com.example.multitenantaop.api;

public class ResourceConflictException extends RuntimeException {
    public ResourceConflictException(String message) { super(message); }
}
