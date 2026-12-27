package com.example.expensetracker.service;

import com.example.expensetracker.repository.NotificationRepository;
import com.example.expensetracker.repository.BudgetAlertEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationWriter {
    private final NotificationRepository notifications;
    private final BudgetAlertEventRepository events;

    public NotificationWriter(NotificationRepository notifications, BudgetAlertEventRepository events) {
        this.notifications = notifications;
        this.events = events;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void store(BudgetAlertEvent event) {
        notifications.insert(event);
        events.markPublished(event.eventId());
    }
}
