package com.example.expensetracker.service;

import com.example.expensetracker.dto.*;
import com.example.expensetracker.entity.User;
import com.example.expensetracker.exception.ResourceConflictException;
import com.example.expensetracker.repository.UserRepository;
import com.example.expensetracker.security.AccessTokenService;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final AuthenticationManager authenticationManager;
    private final AccessTokenService tokens;

    public AuthService(UserRepository users, PasswordEncoder passwords,
                       AuthenticationManager authenticationManager, AccessTokenService tokens) {
        this.users = users;
        this.passwords = passwords;
        this.authenticationManager = authenticationManager;
        this.tokens = tokens;
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        if (users.findByEmail(request.email()).isPresent()) {
            throw new ResourceConflictException("Email already registered.");
        }
        User user = users.save(new User(request.email(), passwords.encode(request.password()), request.fullName()));
        return new RegisterResponse(user.getId(), user.getEmail(), user.getFullName());
    }

    @Transactional
    public LoginResponse login(LoginRequest request) {
        var authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(request.email(), request.password()));
        User user = users.findByEmail(authentication.getName())
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials."));
        return tokens.issue(user.getId());
    }

}
