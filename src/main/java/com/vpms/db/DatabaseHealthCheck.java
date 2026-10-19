package com.vpms.db;

import com.vpms.config.DatabaseConfig;

/** Optional manual check; never prints JDBC exceptions, URLs or credentials. */
public final class DatabaseHealthCheck {
    private DatabaseHealthCheck() { }

    public static boolean check() throws java.io.IOException, java.sql.SQLException {
        try (var connection = new ConnectionFactory(DatabaseConfig.load()).openConnection();
             var statement = connection.prepareStatement("SELECT version FROM schema_version");
             var result = statement.executeQuery()) {
            while (result.next()) {
                if ("1.1.0".equals(result.getString(1))) {
                    return true;
                }
            }
            return false;
        }
    }

    public static void main(String[] args) {
        try {
            if (!check()) {
                System.err.println("VPMS schema version 1.1.0 was not found. Follow docs/OVERSTAY.md.");
                System.exit(1);
            }
            System.out.println("VPMS database connection and schema check passed.");
        } catch (Exception failure) {
            System.err.println("Database check failed. Review private configuration, MySQL service, "
                    + "schema installation and runtime-user permissions. No credentials were logged.");
            System.exit(1);
        }
    }
}
