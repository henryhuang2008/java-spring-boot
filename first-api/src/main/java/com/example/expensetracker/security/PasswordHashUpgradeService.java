package com.example.expensetracker.security;

import com.example.expensetracker.repository.UserRepository;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsPasswordService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PasswordHashUpgradeService implements UserDetailsPasswordService {
    private final UserRepository users;

    public PasswordHashUpgradeService(UserRepository users) {
        this.users = users;
    }

    @Override
    @Transactional
    public UserDetails updatePassword(UserDetails user, String newPasswordHash) {
        int updated = users.replacePasswordHash(user.getUsername(), user.getPassword(), newPasswordHash);
        if (updated != 1) {
            throw new BadCredentialsException("Credentials changed. Sign in again.");
        }
        return User.withUserDetails(user).password(newPasswordHash).build();
    }
}
