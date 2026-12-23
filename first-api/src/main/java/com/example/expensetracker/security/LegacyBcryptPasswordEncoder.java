package com.example.expensetracker.security;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Compatibility for BCrypt hashes, including the original unprefixed hashes. */
public class LegacyBcryptPasswordEncoder implements PasswordEncoder {
    private static final Pattern BCRYPT_HASH = Pattern.compile("\\A\\$2[aby]\\$[0-9]{2}\\$[./A-Za-z0-9]{53}\\z");
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();

    @Override
    public String encode(CharSequence rawPassword) {
        if (!fitsBcrypt(rawPassword)) {
            throw new IllegalArgumentException("Legacy BCrypt password exceeds its byte limit.");
        }
        return bcrypt.encode(rawPassword);
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        return fitsBcrypt(rawPassword) && encodedPassword != null
                && BCRYPT_HASH.matcher(encodedPassword).matches()
                && bcrypt.matches(rawPassword, encodedPassword);
    }

    private static boolean fitsBcrypt(CharSequence rawPassword) {
        return rawPassword != null && rawPassword.toString().getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}
