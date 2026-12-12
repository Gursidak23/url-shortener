package com.moonshot.urlshortener.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Locale;
import java.util.regex.Pattern;

import com.moonshot.urlshortener.domain.AppUser;
import com.moonshot.urlshortener.exception.AccountException;
import com.moonshot.urlshortener.repository.AppUserRepository;
import com.moonshot.urlshortener.security.AccountProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates accounts and checks the rules for usernames and passwords. */
@Service
public class AccountService {

    /** Lower-case letters, digits, dot, dash and underscore; starts with a letter or digit. */
    static final Pattern USERNAME = Pattern.compile("[a-z0-9][a-z0-9._-]{2,31}");
    static final int MIN_PASSWORD = 10;
    /** BCrypt only reads the first 72 bytes; refuse longer rather than silently ignore the rest. */
    static final int MAX_PASSWORD_BYTES = 72;

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final AccountProperties properties;

    public AccountService(AppUserRepository users, PasswordEncoder passwordEncoder, AccountProperties properties) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
    }

    public static String normalise(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    @Transactional
    public AppUser signup(String rawUsername, String password, String inviteCode) {
        if (!properties.signupEnabled()) {
            throw new AccountException(HttpStatus.FORBIDDEN, "Sign-up is closed. Ask the owner for an account.");
        }
        if (properties.inviteRequired() && !sameSecret(properties.inviteCode().trim(), inviteCode)) {
            throw new AccountException(HttpStatus.FORBIDDEN, "That invite code isn't right.");
        }
        String username = normalise(rawUsername);
        if (!USERNAME.matcher(username).matches()) {
            throw new AccountException(HttpStatus.BAD_REQUEST,
                    "Usernames are 3 to 32 characters: letters, digits, dots, dashes or underscores.");
        }
        checkPassword(username, password);
        if (users.existsByUsername(username)) {
            throw taken();
        }
        try {
            return users.saveAndFlush(new AppUser(username, passwordEncoder.encode(password), false, Instant.now()));
        } catch (DataIntegrityViolationException ex) {
            // Two sign-ups raced for the same name.
            throw taken();
        }
    }

    static void checkPassword(String username, String password) {
        if (password == null || password.length() < MIN_PASSWORD) {
            throw new AccountException(HttpStatus.BAD_REQUEST, "Use a password of at least 10 characters.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new AccountException(HttpStatus.BAD_REQUEST, "That password is too long. Keep it under 72 characters.");
        }
        if (password.equalsIgnoreCase(username)) {
            throw new AccountException(HttpStatus.BAD_REQUEST, "Your password can't be the same as your username.");
        }
    }

    private static AccountException taken() {
        return new AccountException(HttpStatus.CONFLICT, "That username is taken. Try another one.");
    }

    private static boolean sameSecret(String expected, String given) {
        if (given == null) {
            return false;
        }
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                given.trim().getBytes(StandardCharsets.UTF_8));
    }
}
