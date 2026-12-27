package com.example.expensetracker.service;

import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@ConditionalOnProperty(name = "app.notifications.transport", havingValue = "local", matchIfMissing = true)
public class LocalBudgetAlertListener {
    private final NotificationWriter writer;

    public LocalBudgetAlertListener(NotificationWriter writer) { this.writer = writer; }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAlert(BudgetAlertEvent event) {
        writer.store(event);
    }
}
