package com.vpms.config;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;

/** Optional local file, overridden by environment variables. Never log this object. */
public final class DatabaseConfig {
    private static final String DEFAULT_URL =
            "jdbc:mysql://localhost:3306/vpms?connectionTimeZone=UTC"
                    + "&connectTimeout=5000&socketTimeout=10000";
    private final String url;
    private final String username;
    private final String password;

    private DatabaseConfig(String url, String username, String password) {
        if (!url.startsWith("jdbc:mysql://")) {
            throw new IllegalArgumentException("Use a MySQL JDBC URL.");
        }
        if (username.isBlank() || password.isBlank()) {
            throw new IllegalArgumentException("Database username and password are required.");
        }
        this.url = url;
        this.username = username;
        this.password = password;
    }

    public static DatabaseConfig load() throws IOException {
        return load(Path.of(System.getProperty("vpms.config", "config/database.properties")), System.getenv());
    }

    static DatabaseConfig load(Path file, Map<String, String> environment) throws IOException {
        Properties properties = new Properties();
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                properties.load(reader);
            }
        }
        return new DatabaseConfig(
                environment.getOrDefault("VPMS_DB_URL", properties.getProperty("db.url", DEFAULT_URL)),
                environment.getOrDefault("VPMS_DB_USER", properties.getProperty("db.username", "")),
                environment.getOrDefault("VPMS_DB_PASSWORD", properties.getProperty("db.password", "")));
    }

    public String url() { return url; }
    public String username() { return username; }
    public String password() { return password; }

    /** Administrator credentials are used only for explicit local password setup. */
    public DatabaseConfig withCredentials(String username, char[] password) {
        return new DatabaseConfig(url, username, new String(password));
    }

    @Override
    public String toString() {
        return "DatabaseConfig[redacted]";
    }
}
