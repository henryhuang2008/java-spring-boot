package com.example.expensetracker.security;

import com.example.expensetracker.entity.User;
import com.example.expensetracker.repository.UserRepository;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class JwtCurrentUser implements CurrentUser {
    private final UserRepository users;

    public JwtCurrentUser(UserRepository users) {
        this.users = users;
    }

    @Override
    public User get() {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken authentication
                && authentication.isAuthenticated()) {
            Long userId = Long.valueOf(authentication.getToken().getSubject());
            return users.findById(userId).orElseThrow(() -> new BadCredentialsException("Invalid credentials."));
        }
        throw new BadCredentialsException("Invalid credentials.");
    }
}
