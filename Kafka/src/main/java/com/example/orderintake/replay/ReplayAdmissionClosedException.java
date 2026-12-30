package com.example.orderintake.replay;

public class ReplayAdmissionClosedException extends RuntimeException {
    public ReplayAdmissionClosedException() {
        super("Replay is paused while admission or database writes are paused");
    }
}
