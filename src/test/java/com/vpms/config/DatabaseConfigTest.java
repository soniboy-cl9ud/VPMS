package com.vpms.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseConfigTest {
    @TempDir
    Path directory;

    @Test
    void environmentConfigurationWorksWithoutALocalFile() throws Exception {
        var config = DatabaseConfig.load(directory.resolve("missing.properties"), Map.of(
                "VPMS_DB_USER", "unit_test_user", "VPMS_DB_PASSWORD", "synthetic-test-value"));
        assertTrue(config.url().startsWith("jdbc:mysql://localhost:3306/vpms?"));
        assertEquals("unit_test_user", config.username());
        assertFalse(config.toString().contains("synthetic-test-value"));
        assertFalse(config.toString().contains("unit_test_user"));
    }

    @Test
    void environmentOverridesLocalFilePerSetting() throws Exception {
        Path file = directory.resolve("database.properties");
        Files.writeString(file, "db.url=jdbc:mysql://localhost:3306/test_schema\n"
                + "db.username=file_user\ndb.password=synthetic-file-value\n");
        var config = DatabaseConfig.load(file, Map.of("VPMS_DB_PASSWORD", "synthetic-env-value"));
        assertEquals("jdbc:mysql://localhost:3306/test_schema", config.url());
        assertEquals("file_user", config.username());
        assertEquals("synthetic-env-value", config.password());
    }

    @Test
    void missingCredentialsFailWithoutRevealingValues() {
        var failure = assertThrows(IllegalArgumentException.class,
                () -> DatabaseConfig.load(directory.resolve("missing"), Map.of()));
        assertEquals("Database username and password are required.", failure.getMessage());
    }

    @Test
    void explicitBlankEnvironmentPasswordDoesNotFallBackToFileSecret() throws Exception {
        Path file = directory.resolve("database.properties");
        Files.writeString(file, "db.username=file_user\ndb.password=synthetic-file-value\n");
        assertThrows(IllegalArgumentException.class,
                () -> DatabaseConfig.load(file, Map.of("VPMS_DB_PASSWORD", "")));
    }

    @Test
    void rejectsNonMysqlUrlWithoutEchoingIt() {
        var failure = assertThrows(IllegalArgumentException.class,
                () -> DatabaseConfig.load(directory.resolve("missing"), Map.of(
                        "VPMS_DB_URL", "jdbc:other:synthetic", "VPMS_DB_USER", "test",
                        "VPMS_DB_PASSWORD", "synthetic-test-value")));
        assertEquals("Use a MySQL JDBC URL.", failure.getMessage());
    }
}
