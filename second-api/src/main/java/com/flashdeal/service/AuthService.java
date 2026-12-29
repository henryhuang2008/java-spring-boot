package com.flashdeal.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.flashdeal.config.JwtProperties;
import com.flashdeal.dto.LoginRequest;
import com.flashdeal.dto.LoginResponse;
import com.flashdeal.entity.User;
import com.flashdeal.mapper.UserMapper;
import java.time.Instant;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;

@Service
public class AuthService {
    private final UserMapper users;
    private final PasswordEncoder passwords;
    private final JwtEncoder tokens;
    private final JwtProperties jwt;

    public AuthService(UserMapper users, PasswordEncoder passwords, JwtEncoder tokens, JwtProperties jwt) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.jwt = jwt;
    }

    public LoginResponse login(LoginRequest request) {
        User user = users.selectOne(Wrappers.<User>lambdaQuery().eq(User::getUsername, request.username()));
        if (user == null || !passwords.matches(request.password(), user.getPasswordHash())) {
            throw new BadCredentialsException("Invalid credentials.");
        }
        Instant issuedAt = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(jwt.issuer()).audience(java.util.List.of(jwt.audience()))
                .subject(user.getId().toString()).issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(jwt.lifetime())).build();
        String token = tokens.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return new LoginResponse(token, "Bearer");
    }
}
