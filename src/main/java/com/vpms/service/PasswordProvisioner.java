package com.vpms.service;

import com.vpms.config.DatabaseConfig;
import com.vpms.db.ConnectionFactory;
import java.sql.SQLException;
import java.util.Arrays;

/** Owner-only local setup. Runtime database privileges are never expanded. */
public final class PasswordProvisioner {
    private final DatabaseConfig runtime;
    private final PasswordHasher passwords;
    private final OwnerConnections connections;

    @FunctionalInterface
    interface OwnerConnections {
        java.sql.Connection open(DatabaseConfig config) throws SQLException;
    }

    public PasswordProvisioner(DatabaseConfig runtime, PasswordHasher passwords) {
        this(runtime, passwords, config -> new ConnectionFactory(config).openConnection());
    }

    PasswordProvisioner(DatabaseConfig runtime, PasswordHasher passwords, OwnerConnections connections) {
        this.runtime = runtime;
        this.passwords = passwords;
        this.connections = connections;
    }

    public void setPassword(String ownerUsername, char[] ownerPassword, String appUsername,
                            char[] newPassword, char[] confirmation) throws SQLException {
        try {
            if (ownerUsername == null || ownerUsername.isBlank() || ownerPassword == null
                    || ownerPassword.length == 0 || appUsername == null || appUsername.isBlank()) {
                throw new IllegalArgumentException("Complete all account fields.");
            }
            if (ownerUsername.strip().equalsIgnoreCase(runtime.username())) {
                throw new IllegalArgumentException("Use the separate MySQL schema-owner account for setup.");
            }
            if (newPassword == null || !Arrays.equals(newPassword, confirmation)) {
                throw new IllegalArgumentException("The new passwords do not match.");
            }
            String hash = passwords.hash(newPassword);
            var owner = runtime.withCredentials(ownerUsername.strip(), ownerPassword);
            try (var connection = connections.open(owner);
                 var statement = connection.prepareStatement(
                         "UPDATE app_user SET password_hash = ? WHERE username = ? AND is_active = 1")) {
                statement.setString(1, hash);
                statement.setString(2, appUsername.strip());
                if (statement.executeUpdate() != 1) {
                    throw new IllegalArgumentException("An active application user with that name was not found.");
                }
            }
        } finally {
            if (ownerPassword != null) Arrays.fill(ownerPassword, '\0');
            if (newPassword != null) Arrays.fill(newPassword, '\0');
            if (confirmation != null) Arrays.fill(confirmation, '\0');
        }
    }
}
