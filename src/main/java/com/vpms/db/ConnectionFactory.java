package com.vpms.db;

import com.vpms.config.DatabaseConfig;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/** One connection per operation. Callers close it with try-with-resources. */
public final class ConnectionFactory {
    private final DatabaseConfig config;

    public ConnectionFactory(DatabaseConfig config) {
        this.config = java.util.Objects.requireNonNull(config);
    }

    public Connection openConnection() throws SQLException {
        var properties = new java.util.Properties();
        properties.setProperty("user", config.username());
        properties.setProperty("password", config.password());
        // Runtime can execute procedures but cannot inspect their bodies. Parameters are bound by index.
        properties.setProperty("noAccessToProcedureBodies", "true");
        Connection connection = DriverManager.getConnection(config.url(), properties);
        try {
            connection.setAutoCommit(true);
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET time_zone = '+00:00'");
                statement.execute("SET SESSION sql_mode = "
                        + "'STRICT_TRANS_TABLES,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION'");
            }
            return connection;
        } catch (SQLException | RuntimeException failure) {
            try {
                connection.close();
            } catch (SQLException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }
    }
}
