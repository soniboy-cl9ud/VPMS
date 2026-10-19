package com.vpms.dao;

import com.vpms.db.ConnectionFactory;
import com.vpms.model.AuthenticatedUser;
import com.vpms.model.UserRole;
import java.sql.SQLException;
import java.util.Optional;

public final class JdbcUserRepository implements UserRepository {
    private final ConnectionFactory connections;

    public JdbcUserRepository(ConnectionFactory connections) { this.connections = connections; }

    @Override
    public Optional<LoginAccount> findByUsername(String username) throws SQLException {
        try (var connection = connections.openConnection();
             var statement = connection.prepareStatement("""
                     SELECT user_id, username, display_name, role, password_hash, is_active
                     FROM app_user WHERE username = ?
                     """)) {
            statement.setString(1, username);
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) return Optional.empty();
                var user = new AuthenticatedUser(rows.getLong("user_id"), rows.getString("username"),
                        rows.getString("display_name"), UserRole.valueOf(rows.getString("role")));
                return Optional.of(new LoginAccount(user, rows.getString("password_hash"),
                        rows.getBoolean("is_active")));
            }
        }
    }
}
