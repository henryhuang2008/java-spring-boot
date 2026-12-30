package com.example.orderintake.admission;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class OrderAdmission {
    private final boolean open;
    private final KafkaBacklogMonitor backlogMonitor;

    public OrderAdmission(@Value("${orders.admission.open:true}") boolean open,
            KafkaBacklogMonitor backlogMonitor) {
        this.open = open;
        this.backlogMonitor = backlogMonitor;
    }

    public boolean isOpen() {
        return open && backlogMonitor.allowsAdmission();
    }
}
