package com.example.multitenantaop.lock;

public class LockBusyException extends RuntimeException {
    public LockBusyException() { super("Order reservation is already in progress"); }
}
