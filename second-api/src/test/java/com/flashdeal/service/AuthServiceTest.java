package com.flashdeal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.flashdeal.config.JwtProperties;
import com.flashdeal.dto.LoginRequest;
import com.flashdeal.entity.User;
import com.flashdeal.mapper.UserMapper;
import java.lang.reflect.Proxy;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.util.ReflectionTestUtils;

class AuthServiceTest {
    @Test
    void validCredentialsProduceBearerToken() {
        var response = service().login(new LoginRequest("demo", "password"));

        assertEquals("signed-token", response.accessToken());
        assertEquals("Bearer", response.tokenType());
    }

    @Test
    void invalidCredentialsReturnUnauthorizedError() {
        assertThrows(BadCredentialsException.class,
                () -> service().login(new LoginRequest("demo", "wrong")));
    }

    private AuthService service() {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", 7L);
        ReflectionTestUtils.setField(user, "passwordHash", "encoded");
        UserMapper users = (UserMapper) Proxy.newProxyInstance(UserMapper.class.getClassLoader(),
                new Class<?>[]{UserMapper.class}, (proxy, method, args) -> user);
        PasswordEncoder passwords = new PasswordEncoder() {
            @Override
            public String encode(CharSequence rawPassword) {
                return "encoded";
            }

            @Override
            public boolean matches(CharSequence rawPassword, String encodedPassword) {
                return "password".contentEquals(rawPassword) && "encoded".equals(encodedPassword);
            }
        };
        JwtEncoder tokens = parameters -> Jwt.withTokenValue("signed-token")
                .header("alg", "HS256").claim("sub", "7").build();
        return new AuthService(users, passwords, tokens,
                new JwtProperties("test-secret", "flashdeal", "flashdeal-api", Duration.ofMinutes(15)));
    }
}
