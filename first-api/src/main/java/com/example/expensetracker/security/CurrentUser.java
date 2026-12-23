package com.example.expensetracker.security;

import com.example.expensetracker.entity.User;

public interface CurrentUser {
    User get();
}
