package com.example.expensetracker.service;

import com.example.expensetracker.dto.LoginRequest;
import com.example.expensetracker.dto.RegisterRequest;
import com.example.expensetracker.entity.User;
import com.example.expensetracker.exception.ResourceConflictException;
import com.example.expensetracker.repository.UserRepository;
import com.example.expensetracker.security.AccessTokenService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    @Mock UserRepository users;
    @Mock PasswordEncoder passwords;
    @Mock AuthenticationManager authenticationManager;
    @Mock AccessTokenService tokens;
    @InjectMocks AuthService service;

    @Test
    void rejectedAuthenticationCannotIssueToken() {
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("Invalid credentials."));
        var request = new LoginRequest("user@example.invalid", UUID.randomUUID().toString());

        assertThrows(BadCredentialsException.class, () -> service.login(request));
        verifyNoInteractions(tokens, users);
    }

    @Test
    void duplicateEmailDoesNotCreateAnotherUser() {
        when(users.findByEmail("user@example.invalid")).thenReturn(Optional.of(mock(User.class)));
        var request = new RegisterRequest(" USER@EXAMPLE.INVALID ", UUID.randomUUID().toString(), "User");

        assertThrows(ResourceConflictException.class, () -> service.register(request));
        verify(users, never()).save(any());
        verifyNoInteractions(passwords);
    }
}
