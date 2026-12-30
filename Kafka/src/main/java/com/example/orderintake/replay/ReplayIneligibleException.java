package com.example.orderintake.replay;

public class ReplayIneligibleException extends RuntimeException {
    public ReplayIneligibleException() {
        super("Order submission conflicts are ineligible for replay");
    }
}
