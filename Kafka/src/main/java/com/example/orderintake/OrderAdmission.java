package com.example.orderintake;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class OrderAdmission {
    private final boolean open;

    public OrderAdmission(@Value("${orders.admission.open:true}") boolean open) {
        this.open = open;
    }

    public boolean isOpen() {
        return open;
    }
}
