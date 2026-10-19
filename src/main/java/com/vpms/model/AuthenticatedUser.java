package com.vpms.model;

import java.util.Objects;

/** Identity returned by authentication; never contains password data. */
public record AuthenticatedUser(long id, String username, String displayName, UserRole role) {
    public AuthenticatedUser {
        if (id <= 0) throw new IllegalArgumentException("Invalid user identity.");
        Objects.requireNonNull(username);
        Objects.requireNonNull(displayName);
        Objects.requireNonNull(role);
    }
}
