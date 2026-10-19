package com.vpms.service;

import com.vpms.dao.UserRepository;
import com.vpms.model.AuthenticatedUser;
import java.sql.SQLException;
import java.util.Arrays;

public final class AuthenticationService {
    private final UserRepository users;
    private final PasswordHasher passwords;

    public AuthenticationService(UserRepository users, PasswordHasher passwords) {
        this.users = users;
        this.passwords = passwords;
    }

    /** Consumes and clears the supplied password buffer on success and failure. */
    public AuthenticatedUser login(String username, char[] password)
            throws SQLException, AuthenticationException {
        try {
            String normalized = username == null ? "" : username.strip();
            if (normalized.isEmpty() || normalized.length() > 50) throw new AuthenticationException();
            var account = users.findByUsername(normalized);
            String hash = account.filter(value -> value.active()).map(value -> value.passwordHash()).orElse(null);
            boolean match = passwords.verify(password, hash);
            if (!match || account.isEmpty() || !account.get().active()) throw new AuthenticationException();
            return account.get().user();
        } finally {
            if (password != null) Arrays.fill(password, '\0');
        }
    }
}
