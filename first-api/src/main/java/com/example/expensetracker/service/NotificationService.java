package com.example.expensetracker.service;

import com.example.expensetracker.dto.NotificationResponse;
import com.example.expensetracker.dto.PageResponse;
import com.example.expensetracker.exception.InvalidRequestException;
import com.example.expensetracker.exception.ResourceNotFoundException;
import com.example.expensetracker.security.CurrentUser;
import com.example.expensetracker.repository.NotificationRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {
    private final NotificationRepository notifications;
    private final CurrentUser currentUser;

    public NotificationService(NotificationRepository notifications, CurrentUser currentUser) {
        this.notifications = notifications;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> list(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new InvalidRequestException("Page must be nonnegative and size must be between 1 and 100, within the supported offset.");
        }
        long userId = currentUser.get().getId();
        long count = notifications.count(userId);
        List<NotificationResponse> rows = notifications.list(userId, page, size);
        return new PageResponse<>(rows, page, size, count, (int) ((count + size - 1) / size));
    }

    @Transactional
    public void markRead(long id) {
        long userId = currentUser.get().getId();
        int changed = notifications.markRead(id, userId);
        if (changed == 0) { throw new ResourceNotFoundException("Notification not found."); }
    }
}
