package com.example.orderintake.replay;

public class ReplayNotFoundException extends RuntimeException {
    public ReplayNotFoundException(int partition, long offset) {
        super("No dead-letter record at partition " + partition + " offset " + offset);
    }
}
